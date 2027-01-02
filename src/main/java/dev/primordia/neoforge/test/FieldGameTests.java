package dev.primordia.neoforge.test;

import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.Talent;
import dev.primordia.neoforge.form.OwnHands;
import dev.primordia.neoforge.network.HandsPayloads;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.core.battle.Shape;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.core.field.FieldLand;
import dev.primordia.neoforge.network.FieldOrderPayload;
import dev.primordia.core.field.FieldRules;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.field.FieldWork;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldBook;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.FieldTrip;
import dev.primordia.neoforge.civ.field.FieldWorlds;
import dev.primordia.neoforge.civ.field.FieldLessons;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.skill.Skills;
import dev.primordia.neoforge.skill.Talents;
import dev.primordia.neoforge.skill.Techniques;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Going to a battlefield and coming back (docs/battlefields.md). Each test has a land of its own. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class FieldGameTests {
    private FieldGameTests() {}

    /** The ground is made on other threads while test ticks race on. No test waits it out unless it fails. */
    private static final int PATIENCE = 60000;

    private static ServerPlayer visitor(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        BlockPos b = helper.absolutePos(new BlockPos(1, 2, 1));
        p.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5, 30, 0);
        p.setOnGround(true);
        return p;
    }

    private static void there(GameTestHelper helper, ServerPlayer p) {
        helper.assertTrue(p.level() instanceof FieldLevel, "Brought to the battlefield");
    }

    private static boolean inZone(ServerPlayer p, FieldSide side) {
        return FieldRules.inZone(side, FieldSize.SMALL, p.getX() - Fields.forTestsMiddle(p), p.getZ(), 0.6);
    }

    private static Path ground(MinecraftServer server, FieldLand land) {
        return DimensionType.getStorageFolder(FieldLevel.key(land), server.getWorldPath(LevelResource.ROOT)).resolve("region");
    }

    private static boolean hasFiles(Path dir) {
        if (!Files.isDirectory(dir)) return false;
        try (var files = Files.list(dir)) {
            return files.findAny().isPresent();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Two people form up facing each other, nothing there can be changed, lost or die, and each goes back where they came from. */
    @GameTest(template = "floor", batch = "battlefields", timeoutTicks = PATIENCE)
    public static void aBattlefieldAndBack(GameTestHelper helper) {
        ServerPlayer p = visitor(helper), foe = visitor(helper);
        MinecraftServer server = p.server;
        Vec3 from = p.position();
        CreatureEntity pet = Primordia.CREATURE.get().create(helper.getLevel());
        pet.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        pet.moveTo(from.x, from.y, from.z);
        pet.tame(p);
        helper.getLevel().addFreshEntity(pet);
        helper.assertTrue(Fields.visit(p, FieldLand.MEADOW) == Fields.Answer.COMING, "They may go");
        helper.assertTrue(Fields.visit(p, FieldLand.MEADOW) == Fields.Answer.ALREADY, "But only once");
        helper.assertTrue(Fields.visit(foe, FieldLand.MEADOW) == Fields.Answer.COMING && p.level() == helper.getLevel(), "Everyone waits where they are");
        helper.startSequence().thenWaitUntil(() -> {
            there(helper, p);
            there(helper, foe);
        }).thenExecute(() -> {
            FieldLevel field = (FieldLevel) p.level();
            helper.assertTrue(inZone(p, FieldSide.NORTH) && inZone(foe, FieldSide.SOUTH), "Each stands on their own side");
            BlockPos under = BlockPos.containing(p.position()).below();
            helper.assertTrue(field.getBlockState(under).isSolid() && field.getBlockState(under.above()).getCollisionShape(field, under.above()).isEmpty(), "On solid ground: " + field.getBlockState(under));
            helper.assertTrue(!field.setBlock(under, Blocks.GOLD_BLOCK.defaultBlockState(), 3) && !field.getBlockState(under).is(Blocks.GOLD_BLOCK), "The ground can't be changed");
            p.hasChangedDimension(); // a real client says so, and until then nothing can hurt them
            helper.assertTrue(!p.hurt(p.damageSources().generic(), 5) && p.getHealth() == p.getMaxHealth(), "Nobody is hurt before the horn");
            pet.carryTo(field, p.position());
            helper.assertTrue(pet.level() == helper.getLevel() && !pet.isRemoved(), "A companion stays behind");
            int half = FieldSize.SMALL.half(), banners = 0;
            for (int x = -half; x <= half; x += FieldRules.BANNERS) for (int up = 40; up < 120; up++)
                if (field.getBlockState(new BlockPos(Fields.forTestsMiddle(p) + x, up, -half)).is(Blocks.BLUE_BANNER)) banners++;
            helper.assertTrue(banners >= 6, "Banners stand along the edge: " + banners);
            helper.assertTrue(rim(p, FieldSide.NORTH) >= 10 && rim(p, FieldSide.SOUTH) >= 10, "and round both zones: " + rim(p, FieldSide.NORTH) + " " + rim(p, FieldSide.SOUTH));
            // Off to look at the other side.
            p.setPos(Fields.forTestsMiddle(p), p.getY(), 0);
        }).thenExecuteAfter(2, () -> {
            helper.assertTrue(inZone(p, FieldSide.NORTH), "They are kept on their side until the horn");
            Fields.soundHorn(p);
        }).thenExecuteAfter(2, () -> {
            helper.assertTrue(Fields.phase(p).orElseThrow() == Fields.Phase.FORMING, "One of two leaders can't hurry the other");
            Fields.order(foe, FieldOrderPayload.of(FieldCommand.Say.HORN, 0));
        }).thenExecuteAfter(2, () -> {
            FieldLevel field = (FieldLevel) p.level();
            helper.assertTrue(Fields.phase(p).orElseThrow() == Fields.Phase.FOUGHT, "The horn has sounded");
            helper.assertTrue(rim(p, FieldSide.NORTH) == 0 && rim(p, FieldSide.SOUTH) == 0, "and the banners round the zones are gone");
            p.getInventory().clearContent();
            p.drop(new ItemStack(Items.DIAMOND, 3), false);
            helper.assertTrue(p.getInventory().countItem(Items.DIAMOND) == 3, "What is thrown away is back in the pack");
            helper.assertTrue(!field.addFreshEntity(new ItemEntity(field, p.getX(), p.getY(), p.getZ(), new ItemStack(Items.DIRT))), "Nothing lies on the ground");
            helper.assertTrue(p.getInventory().countItem(Items.DIRT) == 1, "Whoever is nearest has it");
            p.setPos(Fields.forTestsMiddle(p), p.getY(), 0);
            p.invulnerableTime = 0;
            p.hurt(p.damageSources().fellOutOfWorld(), 10000);
            helper.assertTrue(p.isAlive() && p.getHealth() == p.getMaxHealth() && inZone(p, FieldSide.NORTH), "Nobody dies: they wake behind their line");
            helper.assertTrue(p.getInventory().countItem(Items.DIAMOND) == 3, "with everything they had");
            p.setPos(Fields.forTestsMiddle(p), 90, -FieldSize.SMALL.half() - 10);
            p.setNoGravity(true);
        }).thenExecuteAfter(FieldRules.OUTSIDE - 60, () -> there(helper, p)).thenWaitUntil(() ->
                helper.assertTrue(p.level() == helper.getLevel(), "Past the edge long enough, they have left")
        ).thenExecute(() -> {
            helper.assertTrue(p.position().distanceTo(from) < 0.1 && FieldTrip.of(p).isEmpty(), "Back where they were: " + p.position() + " not " + from);
            there(helper, foe);
            // The rest of the ways home: walking off by some other means, and logging in with nothing standing.
            helper.assertTrue(Fields.leave(foe) && foe.level() == helper.getLevel() && Fields.phase(foe).isEmpty(), "The other leaves by asking");
            pet.discard();
        }).thenWaitUntil(() -> {
            FieldWorlds.forTestsEmpty(FieldLand.MEADOW);
            helper.assertTrue(FieldWorlds.level(FieldLand.MEADOW).isEmpty(), "The empty battle world closes");
        }).thenExecute(() -> {
            helper.assertTrue(server.getLevel(FieldLevel.key(FieldLand.MEADOW)) == null, "and is gone from the server");
            helper.assertTrue(!hasFiles(ground(server, FieldLand.MEADOW)), "with its files");
        }).thenSucceed();
    }

    /** How many banners stand round a side's zone. */
    private static int rim(ServerPlayer p, FieldSide side) {
        int n = 0;
        for (double[] at : FieldRules.rim(side, FieldSize.SMALL)) for (int up = 40; up < 120; up++)
            if (p.level().getBlockState(new BlockPos(Fields.forTestsMiddle(p) + (int) at[0], up, (int) at[1])).getBlock() instanceof net.minecraft.world.level.block.BannerBlock) n++;
        return n;
    }

    /** Two armies form up, fight till one is gone, and everyone goes home. */
    @GameTest(template = "floor", batch = "battlefields_fight", timeoutTicks = PATIENCE)
    public static void twoArmiesFight(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        var bodies = new java.util.ArrayList<CreatureEntity>();
        int side = 16;
        boolean[] wound = {false};
        java.util.Set<Integer> lie = new java.util.HashSet<>(), gone = new java.util.HashSet<>();
        java.util.Set<String> shown = new java.util.HashSet<>();
        var blows = java.util.EnumSet.noneOf(dev.primordia.core.battle.BlowKind.class);
        helper.onEachTick(() -> {
            for (CreatureEntity c : bodies) if (c.combatCue().blow() != null) blows.add(c.combatCue().blow());
            wound[0] |= bodies.stream().anyMatch(CreatureEntity::isWindingUp);
            for (CreatureEntity c : bodies) shown.add(c.combatKind() + " " + c.combatPhase());
            if (p.level() instanceof FieldLevel field) for (CreatureEntity c : bodies) if (c.isDeadOrDying() && c.isRemoved())
                (dev.primordia.neoforge.entity.BattleBodies.forTests(field, c.getId()).isPresent() ? lie : gone).add(c.getId());
        });
        helper.assertTrue(Fields.fight(p, FieldLand.DESERT, army("starter", side), army("starter", side)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(30, () -> {
            FieldLevel field = (FieldLevel) p.level();
            for (var e : field.getAllEntities()) if (e instanceof CreatureEntity c) bodies.add(c);
            helper.assertTrue(bodies.size() == 2 * side, "Everyone stands on the field: " + bodies.size());
            CreatureEntity stray = Primordia.CREATURE.get().create(field);
            stray.moveTo(p.position());
            helper.assertTrue(!field.addFreshEntity(stray), "and nobody else can come");
            CreatureEntity one = bodies.getFirst();
            helper.assertTrue(!one.hurt(one.damageSources().playerAttack(p), 5), "Nobody is hurt before the horn");
            p.getInventory().clearContent();
            helper.assertTrue(Fields.soundHorn(p), "The one who leads may sound it early");
        }).thenWaitUntil(() -> {
            long left = bodies.stream().filter(c -> !c.isRemoved() && c.isAlive()).count();
            helper.assertTrue(left < 2 * side, "Somebody falls");
        }).thenExecute(() -> helper.assertTrue(p.getInventory().isEmpty(), "and drops nothing: " + p.getInventory().items.stream().filter(i -> !i.isEmpty()).toList()))
        .thenExecute(() -> helper.assertTrue(wound[0], "A blow can be seen coming"))
        // The first may fall before anyone has had a blow to guard against, so the battle goes on until one was seen.
        .thenWaitUntil(() -> helper.assertTrue(shown.containsAll(java.util.List.of("SNAP TELL", "SNAP STRIKE", "SNAP GUARD", "SPIT TELL", "SPIT STRIKE")) || Fields.decided(p), "A guard and a shot are made"))
        .thenExecute(() -> helper.assertTrue(shown.containsAll(java.util.List.of("SNAP TELL", "SNAP STRIKE", "SNAP GUARD", "SPIT TELL", "SPIT STRIKE")), "and so can a guard and a shot: " + shown))
        .thenWaitUntil(() -> helper.assertTrue(blows.size() >= 3 || Fields.decided(p), "Different kinds of blow are made"))
        .thenExecute(() -> helper.assertTrue(blows.size() >= 3, "and which kind goes along to be seen: " + blows))
        .thenWaitUntil(() -> helper.assertTrue(!lie.isEmpty() || Fields.decided(p), "Somebody dies"))
        .thenExecute(() -> helper.assertTrue(!lie.isEmpty() && gone.isEmpty(), "The dead lie where they fell: " + lie.size() + " do, " + gone.size() + " are gone"))
        .thenExecute(() -> {
            for (var kind : dev.primordia.core.battle.Impact.Kind.values()) {
                var says = new dev.primordia.neoforge.network.BlowPayload(70_000, 4, -3, new dev.primordia.core.battle.Impact(kind, 0.35, 3, true), dev.primordia.core.companion.MoveRules.HitKind.OPEN);
                var buf = io.netty.buffer.Unpooled.buffer();
                dev.primordia.neoforge.network.BlowPayload.STREAM_CODEC.encode(buf, says);
                helper.assertTrue(buf.readableBytes() <= 12, "A blow is small to send: " + buf.readableBytes());
                var heard = dev.primordia.neoforge.network.BlowPayload.STREAM_CODEC.decode(buf);
                helper.assertTrue(heard.to() == says.to() && heard.by() == says.by() && Math.abs(heard.way() - says.way()) < 0.03 && heard.impact().equals(says.impact()) && heard.on() == says.on(), "and arrives as it was: " + heard);
            }
        })
        .thenWaitUntil(() -> helper.assertTrue(Fields.decided(p), "The battle ends"))
        .thenExecute(() -> Fields.order(p, FieldOrderPayload.of(FieldCommand.Say.FALL_BACK, FieldCommand.ALL))) // too soon to be meant for that
        .thenExecuteAfter(400, () -> {
            helper.assertTrue(p.level() instanceof FieldLevel && Fields.decided(p), "They stay to look round for as long as they like");
            Fields.order(p, FieldOrderPayload.of(FieldCommand.Say.RETREAT, FieldCommand.ALL));
            helper.assertTrue(p.level() == helper.getLevel(), "and go home when they ask to");
        }).thenExecuteAfter(2, () -> {})
        .thenExecute(() -> helper.assertTrue(bodies.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "The armies are gone"))
        .thenSucceed();
    }

    /** Defences are laid by hand before the horn and at no other time, only so many, and only at home; what stands when it is won comes back. The other side lays its own. */
    @GameTest(template = "floor", batch = "battlefields_defences", timeoutTicks = PATIENCE)
    public static void defencesAreLaidBeforeTheHorn(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        var stakes = dev.primordia.neoforge.civ.field.FieldDefences.STAKES_ITEM.get();
        var wall = dev.primordia.neoforge.civ.field.FieldDefences.BARRICADE_ITEM.get();
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(stakes, 3));
        p.getInventory().add(new ItemStack(wall, 3));
        helper.assertTrue(Fields.fight(p, FieldLand.SAVANNA, army("starter", 10), army("starter", 10)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(20, () -> {
            int front = FieldSize.SMALL.between / 2;
            helper.assertTrue(rows(p, FieldSide.SOUTH) > 0, "The other side has laid some: " + rows(p, FieldSide.SOUTH));
            helper.assertTrue(rows(p, FieldSide.NORTH) == 0, "and nobody lays a player's for them");
            p.setYRot(0);
            click(p, 0, 0, 0);
            helper.assertTrue(p.getInventory().countItem(stakes) == 3, "Not in the middle of the field");
            int[] at = room(p, front - 3, -28);
            click(p, 0, at[0], at[1]);
            helper.assertTrue(rows(p, FieldSide.NORTH) == 1 && p.getInventory().countItem(stakes) == 2 && FieldTrip.of(p).orElseThrow().stakes() == 1, "One is laid: " + rows(p, FieldSide.NORTH));
            BlockPos there = top(p, at[0], at[1]).below();
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock(p, there, net.minecraft.core.Direction.UP, net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.Action.START));
            helper.assertTrue(rows(p, FieldSide.NORTH) == 0 && p.getInventory().countItem(stakes) == 3 && FieldTrip.of(p).orElseThrow().stakes() == 0, "and taken up again");
            for (int i = 0; i < 6; i++) {
                int[] next = room(p, front - 3, -28 + i * 9);
                click(p, i < 3 ? 1 : 0, next[0], next[1]);
            }
            helper.assertTrue(rows(p, FieldSide.NORTH) == 4, "A side lays so many and no more: " + rows(p, FieldSide.NORTH));
            helper.assertTrue(p.getInventory().countItem(stakes) == 2 && p.getInventory().countItem(wall) == 0, "and the rest stay in the pack");
            var saved = FieldTrip.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, FieldTrip.of(p).orElseThrow()).getOrThrow();
            helper.assertTrue(FieldTrip.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow().barricades() == 3, "They are kept with the way home");
            Fields.soundHorn(p);
        }).thenExecuteAfter(3, () -> {
            helper.assertTrue(Fields.phase(p).orElseThrow() == Fields.Phase.FOUGHT, "The horn has sounded");
            int[] at = room(p, FieldSize.SMALL.between / 2 + 12, 0);
            click(p, 0, at[0], at[1]);
            helper.assertTrue(rows(p, FieldSide.NORTH) == 4 && p.getInventory().countItem(stakes) == 2, "Now it is too late");
            foes(p).forEach(c -> c.hurt(c.damageSources().genericKill(), 100_000));
        }).thenWaitUntil(() -> helper.assertTrue(Fields.decided(p), "It is won")).thenExecute(() -> {
            helper.assertTrue(p.getInventory().countItem(stakes) == 3 && p.getInventory().countItem(wall) == 3, "What stands comes back: " + p.getInventory().countItem(stakes) + " " + p.getInventory().countItem(wall));
            Fields.leave(p);
            helper.assertTrue(p.level() == helper.getLevel() && p.getInventory().countItem(stakes) == 3 && p.getInventory().countItem(wall) == 3, "and only once");
        }).thenSucceed();
    }

    /** Riders sent at a strong city's line behind all the stakes it may lay run onto them, and are down and hurt. */
    @GameTest(template = "floor", batch = "battlefields_stakes", timeoutTicks = PATIENCE)
    public static void stakesStopACharge(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        var riders = new java.util.ArrayList<CreatureEntity>();
        helper.assertTrue(Fields.fight(p, FieldLand.SAVANNA, FieldForce.forTests(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()), dev.primordia.core.civ.war.Troop.Group.RIDERS, 2, 30),
                FieldForce.forTests(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()), dev.primordia.core.civ.war.Troop.Group.LINE, 1, 24)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(20, () -> {
            for (var e : ((FieldLevel) p.level()).getAllEntities()) if (e instanceof CreatureEntity c && !Fields.foes(p, c).orElse(true)) riders.add(c);
            say(p, FieldCommand.Say.CHARGE, FieldCommand.ALL, -1);
            helper.assertTrue(Fields.soundHorn(p), "Off they go");
        }).thenWaitUntil(() -> helper.assertTrue(Fields.forTestsStopped(p) > 0 || Fields.decided(p), "Somebody runs onto them")).thenExecute(() -> {
            helper.assertTrue(Fields.forTestsStopped(p) > 0, "Stakes stop some of them");
            helper.assertTrue(riders.stream().anyMatch(c -> c.isRemoved() || c.getHealth() < c.getMaxHealth()), "who are hurt");
            Fields.leave(p);
        }).thenSucceed();
    }

    /** Whoever leaves before the horn takes theirs along; whoever leaves after it doesn't; and a battle that never ended gives them back. */
    @GameTest(template = "floor", batch = "battlefields_defences_left", timeoutTicks = PATIENCE)
    public static void defencesOfWhoeverLeaves(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        var stakes = dev.primordia.neoforge.civ.field.FieldDefences.STAKES_ITEM.get();
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(stakes, 2));
        Runnable lay = () -> {
            p.setYRot(0);
            int[] at = room(p, FieldSize.SMALL.between / 2 - 3, 0);
            click(p, 0, at[0], at[1]);
            helper.assertTrue(p.getInventory().countItem(stakes) == 1, "One is laid");
        };
        helper.assertTrue(Fields.fight(p, FieldLand.DESERT, army("starter", 8), army("starter", 8)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(10, () -> {
            lay.run();
            Fields.leave(p);
            helper.assertTrue(p.getInventory().countItem(stakes) == 2, "Before the horn it comes along");
        }).thenExecuteAfter(5, () -> helper.assertTrue(Fields.fight(p, FieldLand.DESERT, army("starter", 8), army("starter", 8)) == Fields.Answer.COMING, "They may go again"))
        .thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(10, () -> {
            lay.run();
            Fields.soundHorn(p);
        }).thenExecuteAfter(5, () -> {
            helper.assertTrue(Fields.phase(p).orElseThrow() == Fields.Phase.FOUGHT, "The horn has sounded");
            Fields.leave(p);
            helper.assertTrue(p.level() == helper.getLevel() && p.getInventory().countItem(stakes) == 1, "After it, it is lost: " + p.getInventory().countItem(stakes));
            FieldTrip.forTestsLies(p, 2, 1);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(p));
            helper.assertTrue(p.getInventory().countItem(stakes) == 3 && p.getInventory().countItem(dev.primordia.neoforge.civ.field.FieldDefences.BARRICADE_ITEM.get()) == 1 && FieldTrip.of(p).isEmpty(), "What lay in a battle that never ended is given back");
        }).thenSucceed();
    }

    /** At home a row is one thing: it stands as three blocks, and goes as one. */
    @GameTest(template = "floor")
    public static void aRowIsOneThing(GameTestHelper helper) {
        var row = dev.primordia.neoforge.civ.field.FieldDefences.BARRICADE.get();
        BlockPos mid = helper.absolutePos(new BlockPos(1, 2, 1));
        var level = helper.getLevel();
        for (int i = -1; i <= 1; i++) {
            level.setBlockAndUpdate(mid.offset(i, -1, 0), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(mid.offset(i, 0, 0), Blocks.AIR.defaultBlockState());
        }
        ServerPlayer p = visitor(helper);
        p.moveTo(mid.getX() + 0.5, mid.getY(), mid.getZ() + 3.5, 180, 0);
        ItemStack held = new ItemStack(row, 1);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
        held.useOn(new net.minecraft.world.item.context.UseOnContext(p, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(mid.below()).add(0, 0.5, 0), net.minecraft.core.Direction.UP, mid.below(), false)));
        for (int i = -1; i <= 1; i++) helper.assertTrue(level.getBlockState(mid.offset(i, 0, 0)).is(row), "Three blocks stand: " + level.getBlockState(mid.offset(i, 0, 0)));
        helper.assertTrue(held.isEmpty(), "for one item");
        level.destroyBlock(mid.offset(1, 0, 0), true, p);
        helper.runAfterDelay(3, () -> {
            for (int i = -1; i <= 1; i++) helper.assertTrue(level.getBlockState(mid.offset(i, 0, 0)).isAir(), "The whole row goes");
            int n = level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(mid).inflate(4), e -> e.getItem().is(row.asItem())).stream().mapToInt(e -> e.getItem().getCount()).sum();
            helper.assertTrue(n == 1, "and drops one: " + n);
            level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(mid).inflate(4)).forEach(net.minecraft.world.entity.Entity::discard);
            helper.succeed();
        });
    }

    /** Right-clicks the ground at a spot from the field's middle, with what is in a slot. */
    private static void click(ServerPlayer p, int slot, int x, int z) {
        p.getInventory().selected = slot;
        BlockPos under = top(p, x, z).below();
        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(p, net.minecraft.world.InteractionHand.MAIN_HAND, under,
                new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(under).add(0, 0.5, 0), net.minecraft.core.Direction.UP, under, false)));
    }

    /** The lowest open block over the ground there; plants are open. */
    private static BlockPos top(ServerPlayer p, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(Fields.forTestsMiddle(p) + x, 120, z);
        while (p.level().getBlockState(at).canBeReplaced()) at.move(0, -1, 0);
        return at.above();
    }

    /** A spot of the north side's, so far out, with room for a row across, at or after {@code along}. */
    private static int[] room(ServerPlayer p, int out, int along) {
        for (int x = along; x < along + 8; x++) {
            boolean free = true;
            for (int i = -1; i <= 1; i++) {
                BlockPos t = top(p, x + i, -out);
                free &= p.level().getBlockState(t.below()).isSolid() && Math.abs(t.getY() - top(p, x, -out).getY()) == 0 && p.level().getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(t)).isEmpty();
            }
            if (free) return new int[]{x, -out};
        }
        throw new IllegalStateException("No room for a row at " + along);
    }

    /** How many rows stand on a side's half of the field. */
    private static int rows(ServerPlayer p, FieldSide side) {
        int n = 0, m = Fields.forTestsMiddle(p), from = FieldSize.SMALL.between / 2 - FieldWork.AHEAD, to = FieldSize.SMALL.between / 2 + FieldSize.ZONE_DEEP;
        for (BlockPos at : BlockPos.betweenClosed(m - FieldSize.ZONE_HALF, 50, Math.min(side.z * from, side.z * to), m + FieldSize.ZONE_HALF, 110, Math.max(side.z * from, side.z * to)))
            if (p.level().getBlockState(at).getBlock() instanceof dev.primordia.neoforge.civ.field.FieldDefences.Row && p.level().getBlockState(at).getValue(dev.primordia.neoforge.civ.field.FieldDefences.Row.PART) == 1) n++;
        return n;
    }

    /** Of a large army only so many stand on the field. When half of those have fallen the next come in, and nobody has won before the last have. */
    @GameTest(template = "floor", batch = "battlefields_waves", timeoutTicks = PATIENCE)
    public static void reservesComeInWaves(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        helper.assertTrue(Fields.fight(p, FieldLand.JUNGLE, army("starter", 60), army("starter", 220)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(120, () -> {
            var now = Fields.forTestsReport(p).orElseThrow();
            helper.assertTrue(foes(p).size() == 150, "At most three in four of the places are one side's: " + foes(p).size());
            helper.assertTrue(now.ours() == 60 && now.waits() == 10 && now.theirs() == 220, "Everybody counts, on the field or not: " + now.ours() + " " + now.waits() + " " + now.theirs());
            helper.assertTrue(Fields.soundHorn(p), "Off they go");
        }).thenExecuteAfter(5, () -> foes(p).stream().limit(70).forEach(c -> c.hurt(c.damageSources().genericKill(), 100_000)))
        .thenExecuteAfter(130, () -> {
            helper.assertTrue(foes(p).size() <= 80, "With fewer than half gone nobody comes: " + foes(p).size());
            foes(p).stream().limit(10).forEach(c -> c.hurt(c.damageSources().genericKill(), 100_000));
        }).thenWaitUntil(() -> helper.assertTrue(foes(p).size() > 120, "Then the rest do: " + foes(p).size()))
        .thenExecute(() -> {
            helper.assertTrue(!Fields.decided(p), "and the battle goes on");
            helper.assertTrue(Fields.leave(p), "They may leave");
        }).thenSucceed();
    }

    /** The enemy's troops on the field with a player. */
    private static java.util.List<CreatureEntity> foes(ServerPlayer p) {
        var out = new java.util.ArrayList<CreatureEntity>();
        for (var e : ((FieldLevel) p.level()).getAllEntities()) if (e instanceof CreatureEntity c && c.isAlive() && Fields.foes(p, c).orElse(false)) out.add(c);
        return out;
    }

    private static CreatureEntity drawnAt(java.util.List<CreatureEntity> foes) { return foes.stream().filter(net.minecraft.world.entity.LivingEntity::isAlive).findFirst().orElseThrow(); }

    private static void aims(ServerPlayer p, CreatureEntity c) {
        var way = c.getBoundingBox().getCenter().subtract(p.getEyePosition());
        p.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        p.setXRot((float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
    }

    /** A player strikes for themselves: troops may guard, a blow from behind hurts more, a sprint knocks down, and who falls watches the rest. */
    @GameTest(template = "floor", batch = "battlefields_own", timeoutTicks = PATIENCE)
    public static void aPlayerFightsInTheBattle(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        var foes = new java.util.ArrayList<CreatureEntity>();
        int[] met = new int[2];
        CreatureEntity[] at = {null};
        helper.assertTrue(Fields.fight(p, FieldLand.DESERT, army("starter", 16), army("starter", 16)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(30, () -> Fields.soundHorn(p)).thenExecuteAfter(5, () -> {
            for (var e : ((FieldLevel) p.level()).getAllEntities()) if (e instanceof CreatureEntity c && Fields.forTestsStand(p, c, 1.5)) foes.add(c);
            helper.assertTrue(foes.size() == 16, "The other side stands there: " + foes.size());
            for (CreatureEntity c : foes) { // in front of each in turn: it is no tick later, so no guard keeps the next blow from counting
                Fields.forTestsStand(p, c, 1.5);
                met[c.hurt(c.damageSources().playerAttack(p), 1) ? 0 : 1]++;
            }
            helper.assertTrue(met[0] > 0 && met[1] > 0, "Some blows from the front land and some are turned aside: " + met[0] + " and " + met[1]);
        }).thenExecuteAfter(20, () -> { // and one they draw back to a side, and let go
            foes.forEach(c -> c.setLastHurtByMob(null));
            at[0] = drawnAt(foes);
        }).thenWaitUntil(() -> {
            p.setHealth(p.getMaxHealth());
            if (at[0].isAlive()) {
                var back = net.minecraft.world.phys.Vec3.directionFromRotation(0, at[0].yBodyRot).scale(-1.5);
                p.setPos(at[0].getX() + back.x, at[0].getY(), at[0].getZ() + back.z);
                aims(p, at[0]);
            } else at[0] = drawnAt(foes);
            if (p.level().getGameTime() % 25 == 0) { // again and again: a hit breaks one off
                OwnHands.handle(p, new HandsPayloads.Does(HandsPayloads.Does.DRAW, dev.primordia.core.battle.Side.LEFT));
                OwnHands.handle(p, new HandsPayloads.Does(HandsPayloads.Does.LOOSE, (dev.primordia.core.battle.Side) null));
            }
            helper.assertTrue(foes.stream().anyMatch(c -> c.getLastHurtByMob() == p), "A blow they draw lands when they let it go");
        }).thenExecuteAfter(20, () -> {
            CreatureEntity c = foes.stream().filter(net.minecraft.world.entity.LivingEntity::isAlive).findFirst().orElseThrow();
            float had = c.getHealth();
            Fields.forTestsStand(p, c, -1.5);
            helper.assertTrue(c.hurt(c.damageSources().playerAttack(p), 1) && c.getHealth() < had, "A blow from behind always lands");
            p.setHealth(1);
            p.die(p.damageSources().mobAttack(c)); // a mock player is always between two worlds, where nothing hurts
            helper.assertTrue(p.isAlive() && p.getHealth() == p.getMaxHealth(), "Who falls is stood up again");
            had = c.getHealth();
            helper.assertTrue(!c.hurt(c.damageSources().playerAttack(p), 1) && c.getHealth() == had, "and strikes nobody any more");
            helper.assertTrue(Fields.leave(p), "They may leave");
        }).thenWaitUntil(() -> helper.assertTrue(p.level() == helper.getLevel(), "and go home")).thenSucceed();
    }

    /** What a player taught their own works in a battle, and nothing of it without (docs/skills.md, "On a battlefield"). */
    @GameTest(template = "floor", batch = "battlefields_taught", timeoutTicks = PATIENCE)
    public static void whatTroopsWereTaughtWorksInTheBattle(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(Presets.ALL.get("biped").apply(p.getUUID())));
        TestPlayers.ready(p);
        var own = new java.util.ArrayList<CreatureEntity>();
        var foes = new java.util.ArrayList<CreatureEntity>();
        helper.assertTrue(Fields.fight(p, FieldLand.DESERT, army("starter", 16), army("starter", 16)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(30, () -> Fields.soundHorn(p)).thenExecuteAfter(5, () -> {
            for (var e : ((FieldLevel) p.level()).getAllEntities()) if (e instanceof CreatureEntity c) (Fields.foes(p, c).orElse(false) ? foes : own).add(c);
            helper.assertTrue(own.size() == 16 && foes.size() == 16, "Two armies: " + own.size() + " and " + foes.size());
            CreatureEntity a = own.get(0), b = own.get(1);
            java.util.List<CreatureEntity> met = foes.stream().filter(c -> !FieldLessons.forTestsAt(c).shooter()).toList();
            for (CreatureEntity c : java.util.List.of(a, b)) c.setPos(p.getX() + 1, p.getY(), p.getZ());
            bites(a, met.get(0));
            bites(b, met.get(0));
            helper.assertTrue(Techniques.theirs(p).contains(a) && !Techniques.theirs(p).contains(met.get(0)), "Their troops are theirs here, and the others aren't");
            helper.assertTrue(!FieldLessons.forTestsAt(met.get(0)).held(), "Two bites by themselves hold nobody");

            for (Skill s : new Skill[] {Skill.CLAWS, Skill.SHOOTING, Skill.TAIL}) Skills.set(p.server, p.getUUID(), s, Skill.TOP);
            for (Talent t : new Talent[] {Talent.JOIN_IN, Talent.KIN_HOLD, Talent.FINISH_IT, Talent.PIN_DOWN}) helper.assertTrue(Talents.choose(p, t), "They learn " + t);
            bites(a, met.get(1));
            helper.assertTrue(FieldLessons.forTestsAt(met.get(1)).held(), "A troop that was taught the grip holds with its bite");
            met.get(2).setPos(p.getX() + 2, p.getY(), p.getZ());
            met.get(2).invulnerableTime = 0;
            helper.assertTrue(FieldLessons.trips(met.get(2), 30) && FieldLessons.forTestsAt(met.get(2)).down() && met.get(2).isOpen(), "One goes down in the battle as it is seen to");
            dev.primordia.neoforge.skill.ClawTechniques.down(p, met.get(2));
            helper.assertTrue(FieldLessons.forTestsAt(b).foe() == met.get(2), "and theirs turn on it");
            foes.stream().filter(c -> FieldLessons.forTestsAt(c).shooter()).findFirst().ifPresentOrElse(c -> {
                FieldLessons.holdFire(c);
                helper.assertTrue(FieldLessons.forTestsAt(c).quiet(), "One that shoots can't for a while");
            }, () -> helper.fail("Somebody shoots there"));
            Fields.leave(p);
        }).thenWaitUntil(() -> helper.assertTrue(p.level() == helper.getLevel(), "and go home")).thenSucceed();
    }

    /** One troop's plain blow at another, as the battle deals it. */
    private static void bites(CreatureEntity by, CreatureEntity to) {
        to.invulnerableTime = 0;
        to.hurt(by.damageSources().mobAttack(by), 0.1f);
    }

    /** The one who leads tells their groups where to stand, and they stand there and not where their captain would have them. */
    @GameTest(template = "floor", batch = "battlefields_orders", timeoutTicks = PATIENCE)
    public static void groupsFollowOrders(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        var line = new java.util.ArrayList<CreatureEntity>();
        helper.assertTrue(Fields.fight(p, FieldLand.SAVANNA, army("starter", 12), army("starter", 12)) == Fields.Answer.COMING, "They may go");
        double[] spot = new double[2];
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(20, () -> {
            for (var e : ((FieldLevel) p.level()).getAllEntities()) if (e instanceof CreatureEntity c && c.getZ() < 0
                    && dev.primordia.core.anim.SquadMarks.troop(c.squadMarks()).orElseThrow().role().group() == dev.primordia.core.civ.war.Troop.Group.LINE) line.add(c);
            helper.assertTrue(line.size() >= 4, "A line stands on this side: " + line.size());
            spot[0] = Fields.forTestsMiddle(p) + 20;
            spot[1] = p.getZ() + 6;
            int who = 1 << dev.primordia.core.civ.war.Troop.Group.LINE.ordinal();
            Fields.order(p, new FieldOrderPayload(FieldCommand.Say.GO, who, Double.NaN, 0, 0, 1, 0, Shape.LINE, -1)); // nonsense is no order
            Fields.order(p, new FieldOrderPayload(FieldCommand.Say.GO, who, spot[0], spot[1], 0, 1, 0, Shape.LINE, -1));
            helper.assertTrue(Fields.soundHorn(p), "Off they go");
        }).thenExecuteAfter(360, () -> {
            double x = line.stream().mapToDouble(CreatureEntity::getX).average().orElseThrow(), z = line.stream().mapToDouble(CreatureEntity::getZ).average().orElseThrow();
            helper.assertTrue(Math.hypot(x - spot[0], z - spot[1]) < 4, "They stand where they were sent: " + (x - spot[0]) + " " + (z - spot[1]));
            CreatureEntity foe = null;
            for (var e : ((FieldLevel) p.level()).getAllEntities()) if (e instanceof CreatureEntity c && c.isAlive() && Fields.foes(p, c).orElse(false)) foe = c;
            helper.assertTrue(foe != null && Fields.forTestsStand(p, foe, -1.5) && foe.hurt(foe.damageSources().playerAttack(p), 1), "The one who leads fights too"); // from behind, where it can't guard
            p.die(p.damageSources().mobAttack(foe));
            foe.invulnerableTime = 0;
            helper.assertTrue(p.isAlive() && !foe.hurt(foe.damageSources().playerAttack(p), 5), "until they fall");
            helper.assertTrue(!p.hurt(p.damageSources().mobAttack(foe), 5), "and then nobody hurts them either");
            Fields.leave(p);
        }).thenWaitUntil(() -> helper.assertTrue(line.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "All is gone when the last player leaves")).thenSucceed();
    }

    /** The orders of the wheel and the map: a reserve waits behind, a plan is for everyone, and a group on the map can be attacked once it has been seen. */
    @GameTest(template = "floor", batch = "battlefields_wheel", timeoutTicks = PATIENCE)
    public static void theWheelAndTheMapGiveOrders(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        helper.assertTrue(Fields.fight(p, FieldLand.SAVANNA, army("starter", 16), army("starter", 16)) == Fields.Answer.COMING, "They may go");
        double[] was = new double[1];
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(20, () -> {
            var before = Fields.forTestsReport(p).orElseThrow();
            helper.assertTrue(before.groups().size() > 1 && before.foes().isEmpty() && before.plan() == -1, "Before the horn nobody has seen the enemy, and the captains choose: " + before);
            helper.assertTrue(before.ours() == 16 && before.theirs() == 16 && before.horn() > 0, "The battle's bar counts both sides, and the horn is to come: " + before);
            helper.assertTrue(before.groups().stream().allMatch(r -> r.mood() == dev.primordia.core.field.GroupMood.STEADY && r.y() > 0), "Everyone is steady: " + before);
            say(p, FieldCommand.Say.PLAN, FieldCommand.ALL, FieldCommand.PLANS.indexOf(dev.primordia.core.battle.Plan.ALL_FORWARD));
            helper.assertTrue(Fields.forTestsReport(p).orElseThrow().plan() == 2, "The plan is picked");
            say(p, FieldCommand.Say.RESERVE, FieldCommand.ALL, -1);
            was[0] = before.groups().stream().mapToDouble(r -> r.z()).average().orElseThrow();
            Fields.soundHorn(p);
        }).thenExecuteAfter(200, () -> {
            var now = Fields.forTestsReport(p).orElseThrow();
            helper.assertTrue(now.groups().stream().allMatch(r -> r.told().orElse(null) == dev.primordia.core.battle.Order.Kind.RESERVE), "All wait: " + now);
            double z = now.groups().stream().mapToDouble(r -> r.z()).average().orElseThrow();
            helper.assertTrue(z < was[0] - 2, "behind where they formed up: " + was[0] + " to " + z);
            say(p, FieldCommand.Say.ATTACK_GROUP, FieldCommand.ALL, 9999);
            helper.assertTrue(Fields.forTestsReport(p).orElseThrow().groups().stream().allMatch(r -> r.told().orElse(null) == dev.primordia.core.battle.Order.Kind.RESERVE), "Nobody goes for a group there isn't");
            say(p, FieldCommand.Say.ROUND_LEFT, 1 << now.groups().getFirst().sort().ordinal(), -1);
            helper.assertTrue(Fields.forTestsReport(p).orElseThrow().groups().getFirst().told().orElse(null) == dev.primordia.core.battle.Order.Kind.GO_ROUND_LEFT, "One goes round");
        }).thenWaitUntil(() -> helper.assertTrue(!Fields.forTestsReport(p).orElseThrow().foes().isEmpty(), "The enemy is seen")).thenExecute(() -> {
            var foe = Fields.forTestsReport(p).orElseThrow().foes().getFirst();
            helper.assertTrue(foe.count() <= foe.came() && foe.came() > 0 && Fields.forTestsReport(p).orElseThrow().horn() == 0, "What came of it is known, and the horn has sounded: " + foe);
            say(p, FieldCommand.Say.ATTACK_GROUP, FieldCommand.ALL, foe.id());
            helper.assertTrue(Fields.forTestsReport(p).orElseThrow().groups().stream().allMatch(r -> r.told().orElse(null) == dev.primordia.core.battle.Order.Kind.CHARGE), "They go for it");
            say(p, FieldCommand.Say.PLAN, FieldCommand.ALL, -1);
            var last = Fields.forTestsReport(p).orElseThrow();
            helper.assertTrue(last.plan() == -1 && last.groups().stream().allMatch(r -> r.told().isEmpty()), "and back to their captains: " + last);
            Fields.leave(p);
        }).thenSucceed();
    }

    /** Fliers sent round go over the enemy through the air and come down behind them. */
    @GameTest(template = "floor", batch = "battlefields_fliers", timeoutTicks = PATIENCE)
    public static void fliersCrossOverTheEnemy(GameTestHelper helper) {
        crossing(helper, "swoopers", c -> c.isNoGravity() && c.getY() > c.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getBlockX(), c.getBlockZ()) + 2.5 && !c.isInvisible());
    }

    /** Diggers sent round go under the enemy out of sight and come up behind them. */
    @GameTest(template = "floor", batch = "battlefields_diggers", timeoutTicks = PATIENCE)
    public static void diggersCrossUnderTheEnemy(GameTestHelper helper) {
        crossing(helper, "delvers", CreatureEntity::isInvisible);
    }

    private static void crossing(GameTestHelper helper, String troop, java.util.function.Predicate<CreatureEntity> crosses) {
        ServerPlayer p = visitor(helper);
        var own = new java.util.ArrayList<CreatureEntity>();
        java.util.Set<Integer> went = new java.util.HashSet<>(), behind = new java.util.HashSet<>();
        boolean[] struck = {false};
        helper.assertTrue(Fields.fight(p, FieldLand.DESERT, FieldForce.forTests(body(), troop(troop), 12), FieldForce.forTests(body(), troop("frillneck"), 12)) == Fields.Answer.COMING, "They may go");
        helper.onEachTick(() -> {
            for (CreatureEntity c : own) if (c.isAlive() && !c.isRemoved()) {
                if (crosses.test(c)) {
                    went.add(c.getId());
                    if (!struck[0]) {
                        struck[0] = true;
                        float had = c.getHealth();
                        c.invulnerableTime = 0;
                        helper.assertTrue(!c.hurt(c.damageSources().mobAttack(c), 5) && c.getHealth() == had, "No blow reaches it on its way");
                    }
                } else if (went.contains(c.getId()) && !c.noPhysics && !c.isNoGravity() && !c.isInvisible()) behind.add(c.getId());
            }
        });
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(20, () -> {
            for (var e : ((FieldLevel) p.level()).getAllEntities()) if (e instanceof CreatureEntity c && !Fields.foes(p, c).orElse(true)) own.add(c);
            helper.assertTrue(own.size() == 12, "They stand ready: " + own.size());
            Fields.soundHorn(p);
            say(p, FieldCommand.Say.ROUND_LEFT, FieldCommand.ALL, -1);
        }).thenWaitUntil(() -> helper.assertTrue(went.size() >= 8 || Fields.decided(p), "They cross: " + went.size()))
        .thenExecute(() -> helper.assertTrue(went.size() >= 8, "They crossed before it was over: " + went.size()))
        .thenWaitUntil(() -> helper.assertTrue(behind.size() >= 6 || Fields.decided(p), "and are on the ground again: " + behind.size()))
        .thenExecute(() -> {
            helper.assertTrue(behind.size() >= 6, "They are bodies like any other again: " + behind.size());
            Fields.leave(p);
        }).thenSucceed();
    }

    private static dev.primordia.core.genome.Genome body() {
        return Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
    }

    private static dev.primordia.core.civ.war.Troop troop(String id) {
        return dev.primordia.core.civ.war.Troop.byId(id).orElseThrow();
    }

    private static void say(ServerPlayer p, FieldCommand.Say what, int who, int target) {
        Fields.order(p, new FieldOrderPayload(what, who, p.getX(), p.getZ(), 0, 1, 0, Shape.LINE, target));
    }

    private static FieldForce army(String body, int count) {
        return FieldForce.sample(Presets.ALL.get(body).apply(java.util.UUID.randomUUID()), 0x3F6FD8, dev.primordia.core.battle.Plan.Nature.city(3), count, 2);
    }

    /** Someone who glides or falls is brought all the same, and comes back to the ground below them. */
    @GameTest(template = "floor", batch = "battlefields_air", timeoutTicks = PATIENCE)
    public static void aGliderComesToTheBattleToo(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        Vec3 ground = p.position(); // a lid of barriers closes the room a little higher
        p.setNoGravity(true);
        p.moveTo(ground.x, ground.y + 2, ground.z);
        p.setOnGround(false);
        helper.assertTrue(Fields.fight(p, FieldLand.MEADOW, army("starter", 16), army("starter", 16)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(5, () -> {
            double y = FieldTrip.of(p).orElseThrow().y();
            helper.assertTrue(Math.abs(y - ground.y) < 1.1, "The way back leads to the ground at " + ground.y + ", not " + y);
            Fields.leave(p);
        }).thenWaitUntil(() -> helper.assertTrue(p.level() == helper.getLevel() && Math.abs(p.getY() - ground.y) < 1.1, "Back on the ground")).thenSucceed();
    }

    /** A square's own land is read once and kept, a file left by a crash is cleared, and whoever logged out there logs in where they came from. */
    @GameTest(template = "floor", batch = "battlefields_login", timeoutTicks = PATIENCE)
    public static void loggingOutOnABattlefield(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        MinecraftServer server = p.server;
        Vec3 from = p.position();
        String home = helper.getLevel().dimension().location().toString();
        int x = FieldRules.square(p.getBlockX()), z = FieldRules.square(p.getBlockZ());
        helper.assertTrue(Fields.visit(p, null) == Fields.Answer.COMING, "They may go");
        FieldLand[] land = new FieldLand[1];
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecute(() -> {
            land[0] = ((FieldLevel) p.level()).land();
            var kept = FieldBook.get(server).find(home, x, z);
            helper.assertTrue(kept.isPresent() && kept.get().place().land() == land[0], "The square keeps its battlefield");
            helper.assertTrue(WorldStoreGameTests.reload(server, FieldBook.KIND).get().equals(FieldBook.get(server).get()), "and it reads back as it was");

            FieldLevel left = (FieldLevel) p.level();
            p.getInventory().clearContent();
            var trident = new net.minecraft.world.entity.projectile.ThrownTrident(left, p, new ItemStack(Items.TRIDENT));
            trident.pickup = net.minecraft.world.entity.projectile.AbstractArrow.Pickup.ALLOWED;
            left.addFreshEntity(trident);
            var parrot = net.minecraft.world.entity.EntityType.PARROT.create(left);
            parrot.moveTo(p.position());
            parrot.tame(p);
            left.addFreshEntity(parrot);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(p));
            helper.assertTrue(p.getInventory().countItem(Items.TRIDENT) == 1, "Their trident is not left behind");
            var birds = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.Parrot.class, new net.minecraft.world.phys.AABB(BlockPos.containing(from)).inflate(3));
            helper.assertTrue(birds.size() == 1, "nor their parrot: " + birds.size());
            birds.getFirst().discard();
            helper.assertTrue(Fields.phase(p).isEmpty() && FieldTrip.of(p).isPresent(), "Logging out leaves the battle, and the way back is kept");
            Path players;
            try {
                players = Files.createTempDirectory("primordia-players");
                CompoundTag tag = new CompoundTag();
                tag.putString("Dimension", FieldLevel.key(land[0]).location().toString());
                NbtIo.writeCompressed(tag, players.resolve(p.getStringUUID() + ".dat"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            NeoForge.EVENT_BUS.post(new PlayerEvent.LoadFromFile(p, players.toFile(), p.getStringUUID()));
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(p));
            helper.assertTrue(p.level() == helper.getLevel() && p.position().distanceTo(from) < 0.1 && FieldTrip.of(p).isEmpty(), "They log in where they came from: " + p.position());

            // Nobody gets in by other means.
            FieldLevel field = FieldWorlds.level(land[0]).orElseThrow();
            p.teleportTo(field, 0.5, 90, 0.5, 0, 0);
            helper.assertTrue(p.level() == helper.getLevel(), "A battlefield is only reached by a battle");
            p.setOnGround(true);
        }).thenWaitUntil(() -> {
            FieldWorlds.forTestsEmpty(land[0]);
            helper.assertTrue(FieldWorlds.level(land[0]).isEmpty(), "The empty battle world closes");
        }).thenExecute(() -> {
            try { // as if the server had crashed with it open
                Files.createDirectories(ground(server, land[0]));
                Files.writeString(ground(server, land[0]).resolve("r.0.0.mca"), "not ground");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            helper.assertTrue(Fields.visit(p, null) == Fields.Answer.COMING, "They go again");
        }).thenWaitUntil(() -> there(helper, p)).thenExecute(() -> {
            helper.assertTrue(((FieldLevel) p.level()).land() == land[0] && Fields.leave(p), "to the same land, on fresh ground");
            helper.assertTrue(p.position().distanceTo(from) < 0.1, "and back");
            p.setOnGround(true);
        }).thenWaitUntil(() -> {
            FieldWorlds.forTestsEmpty(land[0]);
            helper.assertTrue(FieldWorlds.level(land[0]).isEmpty(), "The empty battle world closes again");
        }).thenSucceed();
    }
}
