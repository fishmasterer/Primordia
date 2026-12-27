package dev.primordia.neoforge.test;

import dev.primordia.neoforge.entity.Presets;
import dev.primordia.core.battle.Shape;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.core.field.FieldLand;
import dev.primordia.neoforge.network.FieldOrderPayload;
import dev.primordia.core.field.FieldRules;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldBook;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.FieldTrip;
import dev.primordia.neoforge.civ.field.FieldWorlds;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.entity.CreatureEntity;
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

    /** A player strikes for themselves: troops may guard, a blow from behind hurts more, a sprint knocks down, and who falls watches the rest. */
    @GameTest(template = "floor", batch = "battlefields_own", timeoutTicks = PATIENCE)
    public static void aPlayerFightsInTheBattle(GameTestHelper helper) {
        ServerPlayer p = visitor(helper);
        var foes = new java.util.ArrayList<CreatureEntity>();
        int[] met = new int[2];
        helper.assertTrue(Fields.fight(p, FieldLand.DESERT, army("starter", 16), army("starter", 16)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> there(helper, p)).thenExecuteAfter(30, () -> Fields.soundHorn(p)).thenExecuteAfter(5, () -> {
            for (var e : ((FieldLevel) p.level()).getAllEntities()) if (e instanceof CreatureEntity c && Fields.forTestsStand(p, c, 1.5)) foes.add(c);
            helper.assertTrue(foes.size() == 16, "The other side stands there: " + foes.size());
            for (CreatureEntity c : foes) { // in front of each in turn: it is no tick later, so no guard keeps the next blow from counting
                Fields.forTestsStand(p, c, 1.5);
                met[c.hurt(c.damageSources().playerAttack(p), 1) ? 0 : 1]++;
            }
            helper.assertTrue(met[0] > 0 && met[1] > 0, "Some blows from the front land and some are turned aside: " + met[0] + " and " + met[1]);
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
