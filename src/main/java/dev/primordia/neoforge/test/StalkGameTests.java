package dev.primordia.neoforge.test;

import dev.primordia.core.anim.Personality;
import dev.primordia.core.companion.Bond;
import dev.primordia.core.companion.LivedThrough;
import dev.primordia.core.companion.Order;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.companion.Stalk.Phase;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.CreatureRecord;
import dev.primordia.neoforge.entity.PackCommands;
import dev.primordia.neoforge.entity.PackStalk;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.primordia.neoforge.test.PackFightGameTests.companion;
import static dev.primordia.neoforge.test.PackFightGameTests.field;
import static dev.primordia.neoforge.test.PackFightGameTests.owner;
import static dev.primordia.neoforge.test.PackFightGameTests.quietField;

/** Companions that read their owner: the stalk, the strike, what they live through, and herds that turn. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class StalkGameTests {
    private StalkGameTests() {}

    private static void crouch(ServerPlayer p, boolean low) {
        p.setShiftKeyDown(low);
        p.setPose(low ? Pose.CROUCHING : Pose.STANDING);
    }

    /** Mock players don't tick, so their pack reads them here. */
    private static void reads(GameTestHelper helper, ServerPlayer p, Runnable each) {
        helper.onEachTick(() -> {
            p.tickCount++;
            each.run();
            if (helper.getTick() % 5 == 0) PackStalk.tick(p);
        });
    }

    private static CreatureEntity friend(GameTestHelper helper, ServerPlayer p, double x, double z, Place place, int bond) {
        CreatureEntity c = companion(helper, p, x, z);
        c.setOrder(Order.FOLLOW);
        c.packFight().placeForTest(place);
        c.bond.add(bond);
        return c;
    }

    private static Pig pig(GameTestHelper helper, double x, double z) {
        Pig pig = helper.spawn(EntityType.PIG, new BlockPos(3, 1, 3));
        pig.moveTo(helper.absoluteVec(new Vec3(x, 1, z)));
        pig.setNoAi(true);
        pig.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(400);
        pig.setHealth(400);
        return pig;
    }

    private static CreatureEntity plantEater(GameTestHelper helper, long herd, BlockPos at) {
        CreatureEntity c = WildSpawnGameTests.wildOne(helper, "starter", herd, at);
        c.setGenome(dev.primordia.core.genome.GenomeEdits.addPart(c.genome().orElseThrow().withParts(c.genome().orElseThrow().parts().stream().filter(x -> !x.partId().contains("mouth")).toList()),
                dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:mouth_grazer").orElseThrow()));
        return c;
    }

    /** Each takes its own place and holds, however long; the owner's blow sends them in, the healer apart. */
    @GameTest(template = "floor", batch = "stalkplaces", timeoutTicks = 700)
    public static void thePackTakesItsPlacesAndStrikesWithYou(GameTestHelper helper) {
        field(helper, 24);
        ServerPlayer p = owner(helper, 3, 12);
        Pig pig = pig(helper, 3, 0);
        CreatureEntity runner = friend(helper, p, 1, 14, Place.CIRCLE, Bond.MAX), striker = friend(helper, p, 5, 14, Place.FLANK, Bond.MAX),
                healer = friend(helper, p, 3, 14, Place.FAR, Bond.MAX), fresh = friend(helper, p, 4, 13, Place.CIRCLE, 0);
        List<CreatureEntity> all = List.of(runner, striker, healer, fresh);
        crouch(p, true);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
        reads(helper, p, () -> {
            long t = helper.getTick();
            if (t < 400) for (CreatureEntity c : all) helper.assertTrue(c.getTarget() == null, "Nobody goes in before the owner strikes");
            if (t == 60) for (CreatureEntity c : all) helper.assertTrue(c.isShiftKeyDown(), "It should be low: " + WildSpawnGameTests.running(c));
            if (t == 400) {
                helper.assertTrue(PackStalk.phaseForTest(p) == Phase.HOLD, "Still stalking");
                helper.assertTrue(runner.getZ() < pig.getZ() + 2 && runner.distanceTo(pig) > 5, "The Runner should be round the far side: " + runner.position().subtract(pig.position()));
                helper.assertTrue(Math.abs(striker.getX() - pig.getX()) > 4 && striker.distanceTo(pig) < 13, "The Striker should be to one side: " + striker.position().subtract(pig.position()));
                helper.assertTrue(healer.distanceTo(pig) > 15, "The Healer should lie well back: " + healer.position().subtract(pig.position()));
                helper.assertTrue(fresh.distanceTo(p) < 8, "One that hardly knows its owner stays by them: " + fresh.distanceTo(p));
                p.attack(pig);
            }
            if (t == 460) {
                for (CreatureEntity c : List.of(runner, striker, fresh)) helper.assertTrue(c.getTarget() == pig, "It should have gone in: " + WildSpawnGameTests.running(c));
                helper.assertTrue(healer.getTarget() == null, "The Healer stays out of it");
                helper.assertFalse(runner.isShiftKeyDown() && striker.isShiftKeyDown() && fresh.isShiftKeyDown(), "They are up");
                helper.succeed();
            }
        });
    }

    /** Standing up, a whistle order and an attack each end it, and a tame or fed thing never starts it. */
    @GameTest(template = "floor", batch = "stalkends", timeoutTicks = 500)
    public static void theOwnerStaysInCharge(GameTestHelper helper) {
        field(helper, 16);
        ServerPlayer p = owner(helper, 3, 8);
        Pig pig = pig(helper, 3, 0);
        CreatureEntity c = friend(helper, p, 5, 9, Place.FRONT, Bond.MAX);
        c.setOrder(Order.HUNT);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
        crouch(p, true);
        Zombie[] z = new Zombie[1];
        reads(helper, p, () -> {
            switch ((int) helper.getTick()) {
                case 40 -> {
                    helper.assertTrue(PackStalk.phaseForTest(p) == Phase.HOLD, "It reads the stalk");
                    crouch(p, false);
                }
                case 90 -> {
                    helper.assertTrue(PackStalk.phaseForTest(p) == Phase.NONE && !c.isShiftKeyDown(), "Standing up ends it");
                    crouch(p, true);
                }
                case 130 -> {
                    helper.assertTrue(PackStalk.phaseForTest(p) == Phase.HOLD, "It reads the next one");
                    PackCommands.hold(p, p.blockPosition());
                    PackCommands.recall(p);
                }
                case 170 -> {
                    helper.assertTrue(PackStalk.phaseForTest(p) == Phase.NONE, "A whistle order ends it, crouched or not");
                    crouch(p, false);
                }
                case 180 -> crouch(p, true);
                case 215 -> {
                    helper.assertTrue(PackStalk.phaseForTest(p) == Phase.HOLD, "And it reads them again once they have stood");
                    z[0] = helper.spawn(EntityType.ZOMBIE, new BlockPos(5, 1, 11));
                    z[0].setNoAi(true);
                    z[0].setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
                }
                case 270 -> {
                    helper.assertTrue(c.getTarget() == null, "On the Hunt order it leaves a monster that minds its own business");
                    z[0].setTarget(p);
                }
                default -> {
                    if (helper.getTick() > 270 && c.getTarget() == z[0]) {
                        z[0].discard();
                        helper.succeed();
                    }
                }
            }
        });
    }

    /** What knocked it out leaves a mark that is saved with it, and beating that beside its owner wears it away. */
    @GameTest(template = "floor")
    public static void itRemembersWhatItLivedThrough(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        ServerPlayer p = owner(helper, 3, 3);
        CreatureEntity c = friend(helper, p, 2, 2, Place.FLANK, 0);
        c.setNoAi(true);
        Zombie z = helper.spawn(EntityType.ZOMBIE, new BlockPos(4, 1, 4));
        z.setNoAi(true);
        Personality before = c.temper().temperament();
        for (int i = 0; i < 20 && !c.isDowned(); i++) {
            c.invulnerableTime = 0;
            c.hurt(helper.getLevel().damageSources().mobAttack(z), 1000);
        }
        helper.assertTrue(c.isDowned() && c.temper().lived().marked("minecraft:zombie"), "A zombie's mark: " + c.temper().lived().marks());
        CompoundTag tag = new CompoundTag();
        c.toRecord().write(tag, helper.getLevel().registryAccess());
        String lived = CreatureRecord.read(tag, helper.getLevel().registryAccess()).bond().orElseThrow().lived();
        helper.assertTrue(LivedThrough.load(lived).marked("minecraft:zombie"), "Saved: " + lived);
        helper.assertTrue(before != null, "It has a temperament");
        c.getUp(1);
        for (int i = 0; i < LivedThrough.WEAR; i++) {
            Zombie foe = helper.spawn(EntityType.ZOMBIE, new BlockPos(4, 1, 2));
            foe.setNoAi(true);
            c.setTarget(foe);
            foe.hurt(helper.getLevel().damageSources().playerAttack(p), 1000);
        }
        helper.assertFalse(c.temper().lived().marked("minecraft:zombie"), "Two wins wear it away");
        z.discard();
        helper.succeed();
    }

    /** A player's blow sends the whole herd off together, and it turns from a companion in its way. */
    @GameTest(template = "floor", batch = "stalkherd", timeoutTicks = 200)
    public static void aStruckHerdRunsAndTurns(GameTestHelper helper) {
        field(helper, 24);
        ServerPlayer p = owner(helper, 3, 9);
        List<CreatureEntity> herd = List.of(plantEater(helper, 9301, new BlockPos(3, 1, 6)),
                plantEater(helper, 9301, new BlockPos(1, 1, 5)), plantEater(helper, 9301, new BlockPos(5, 1, 5)));
        for (CreatureEntity m : herd) helper.assertTrue(m.isWildHerbivore(), "Setup: plant-eaters");
        CreatureEntity c = friend(helper, p, 4, -4, Place.CIRCLE, Bond.MAX);
        c.setNoAi(true);
        herd.get(0).hurt(helper.getLevel().damageSources().playerAttack(p), 1);
        for (CreatureEntity m : herd) helper.assertTrue(m.foodChain().threat() == p, "All of it runs");
        double[] side = {0}, nearest = {99};
        helper.onEachTick(() -> {
            for (CreatureEntity m : herd) nearest[0] = Math.min(nearest[0], m.distanceTo(c));
            side[0] = Math.max(side[0], Math.abs(herd.stream().mapToDouble(CreatureEntity::getX).average().orElse(0) - c.getX()));
            for (CreatureEntity m : herd) helper.assertTrue(m.getTarget() == null || helper.getTick() < 20 || m.foodChain().threat() == null, "It is running, not fighting");
            if (helper.getTick() == 80) {
                double far = herd.stream().mapToDouble(m -> m.distanceTo(p)).average().orElse(0);
                helper.assertTrue(far > 11, "It got away: " + far);
                helper.assertTrue(side[0] > 4 && nearest[0] > 3, "It turned off to one side: " + side[0] + ", nearest " + nearest[0]);
                helper.succeed();
            }
        });
    }

    /** One with wings waits on the high ground over the prey, and comes down on it. */
    @GameTest(template = "floor", batch = "stalkledge", timeoutTicks = 700)
    public static void aFlierWaitsAboveAndComesDown(GameTestHelper helper) {
        waitsAbove(helper, false);
    }

    /** A skittish one stops dead each time the pig stirs, and that must not count as finding no way up. */
    @GameTest(template = "floor", batch = "stalkledge_shy", timeoutTicks = 700)
    public static void aSkittishFlierStillGetsUpWhenThePreyStirs(GameTestHelper helper) {
        waitsAbove(helper, true);
    }

    private static void waitsAbove(GameTestHelper helper, boolean stirs) {
        quietField(helper, 24);
        // A hill of steps to one side of the pig, highest at its middle.
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) for (int y = 1; y <= Math.min(4, 6 - Math.max(Math.abs(x), Math.abs(z))); y++) {
            helper.setBlock(new BlockPos(3 - 11 + x, y, -3 + z), Blocks.STONE);
            helper.setBlock(new BlockPos(3 + 11 + x, y, -3 + z), Blocks.STONE);
        }
        ServerPlayer p = owner(helper, 3, 11);
        Pig pig = pig(helper, 3, 0);
        CreatureEntity c = companion(helper, p, 3, 13, "leg_fast", "leg_fast", "mouth_basic", "eyes_basic", "wing_membrane");
        c.packFight().placeForTest(Place.BEHIND);
        if (stirs) {
            c.temper().natureForTest(Personality.SKITTISH);
            helper.onEachTick(() -> {
                if (helper.getTick() < 200 && helper.getTick() % 26 == 0) pig.setDeltaMovement(0.08, 0, 0);
            });
        }
        c.bond.add(Bond.MAX);
        crouch(p, true);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
        boolean[] flew = {false};
        reads(helper, p, () -> {
            if (helper.getTick() == 450) {
                helper.assertTrue(c.getY() - pig.getY() >= 3, "It should lie up on the hill: " + c.position().subtract(pig.position()) + " " + c.temper().temperament() + WildSpawnGameTests.running(c));
                p.attack(pig);
            }
            flew[0] |= helper.getTick() > 450 && c.isGliding();
            if (flew[0] && c.distanceTo(pig) < 5) helper.succeed();
        });
    }
}
