package dev.primordia.neoforge.test;

import dev.primordia.core.anim.DeathMotion;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.moment.GrantBeats;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.arena.Arena;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.arena.Grants;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.progress.ApexDesigns;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The scene in which an apex's move becomes the players' (docs/apex-moves.md), on the server's side: who stands where, and that nothing hurts them. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class GrantGameTests {
    private static final int PATIENCE = 60000, SCENE = (int) (GrantBeats.LENGTH * 20);

    private static ServerPlayer visitor(GameTestHelper helper, double x) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        NestBlock.hatch(p);
        p.moveTo(helper.absoluteVec(new Vec3(x, 2, 4.5)));
        return p;
    }

    private static void there(GameTestHelper helper, List<ServerPlayer> who) {
        for (ServerPlayer p : who) helper.assertTrue(ArenaLevel.is(p.level()) && Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT, "All are there, and it has begun");
    }

    private static boolean hurts(ServerPlayer p) {
        p.hasChangedDimension();
        p.invulnerableTime = 0;
        float before = p.getHealth();
        p.hurt(p.damageSources().cactus(), 1);
        return p.getHealth() < before;
    }

    private static boolean onMark(ServerPlayer p, GrantBeats.Stage s, double[] mark) {
        double[] at = s.at(mark[0], 0, mark[1]);
        return Math.hypot(p.getX() - at[0], p.getZ() - at[2]) < 0.6 && Math.abs(p.getY() - s.y()) < 2.5;
    }

    /** Three beat the Miremother, and one of them only looked on: the two who fought stand before her, and all three are safe until it is over. One of them leaves in the middle of it. */
    @GameTest(template = "floor", batch = "grantBeaten", timeoutTicks = PATIENCE)
    public static void aGrantForTwoOfThree(GameTestHelper helper) {
        ServerPlayer a = visitor(helper, 1.5), b = visitor(helper, 4.5), c = visitor(helper, 7.5);
        var land = ApexDesigns.Lair.SWAMP;
        helper.assertTrue(Grants.forTestsBegin(List.of(a, b, c), land, ApexDesigns.load(helper.getLevel(), land.design), List.of(), false) == Arenas.Answer.COMING, "They may go");
        Arena[] in = new Arena[1];
        Vec3[] stood = new Vec3[1];
        helper.startSequence().thenWaitUntil(() -> there(helper, List.of(a, b, c))).thenExecuteAfter(ArenaRules.READY + 5, () -> {
            in[0] = Arenas.forTestsArena(a);
            helper.assertTrue(hurts(a), "In the fight it hurts");
            Grants.forTestsWin(List.of(a, b));
            stood[0] = c.position();
            helper.assertTrue(Grants.forTestsStage(in[0]) == null, "First she falls");
            helper.assertTrue(!hurts(a) && !hurts(c), "and from then on nothing hurts them");
        }).thenExecuteAfter(DeathMotion.ticks("mire", true) + 8, () -> {
            var s = Grants.forTestsStage(in[0]);
            helper.assertTrue(s != null, "Then the scene begins");
            double[][] marks = GrantBeats.marks(2);
            helper.assertTrue(onMark(a, s, marks[0]) && onMark(b, s, marks[1]) || onMark(a, s, marks[1]) && onMark(b, s, marks[0]), "with both who fought on their marks: " + a.position() + ", " + b.position() + " at " + s);
            helper.assertTrue(c.position().distanceTo(stood[0]) < 3, "and the one who only looked on left where they were");
            helper.assertTrue(!hurts(a) && !hurts(b) && !hurts(c), "Nothing hurts them in it");
            helper.assertTrue(ApexPowers.earned(a).equals(List.of(ApexMove.TONGUE_LASH)) && ApexPowers.earned(b).equals(List.of(ApexMove.TONGUE_LASH)) && ApexPowers.earned(c).isEmpty(), "Those who fought have her move");
            helper.assertTrue(Grants.forTestsHidden(in[0], 2) == 0, "Nothing hides them: " + Grants.forTestsHidden(in[0], 2));
            helper.assertTrue(!ApexPowers.unlocked(a), "which waits for the Tribe stage");
            Arenas.leave(b);
        }).thenExecuteAfter(SCENE + 12, () -> {
            helper.assertTrue(Grants.forTestsStage(in[0]) == null && !hurts(a), "When it is over the arena is won, where nothing hurts until they go home");
            for (ServerPlayer p : List.of(a, c)) Arenas.leave(p);
        }).thenSucceed();
    }

    /** One who befriends the Wreckback is stood before it, and it stays where it bowed. */
    @GameTest(template = "floor", batch = "grantFriend", timeoutTicks = PATIENCE)
    public static void aGrantFromAFriend(GameTestHelper helper) {
        ServerPlayer a = visitor(helper, 4.5);
        var land = ApexDesigns.Lair.COAST;
        helper.assertTrue(Grants.forTestsBegin(List.of(a), land, ApexDesigns.load(helper.getLevel(), land.design), List.of(), true) == Arenas.Answer.COMING, "They may go");
        Arena[] in = new Arena[1];
        helper.startSequence().thenWaitUntil(() -> there(helper, List.of(a))).thenExecuteAfter(ArenaRules.READY + 5, () -> {
            in[0] = Arenas.forTestsArena(a);
            Grants.forTestsWin(List.of(a));
        }).thenExecuteAfter(100, () -> {
            var s = Grants.forTestsStage(in[0]);
            helper.assertTrue(s != null && onMark(a, s, GrantBeats.marks(1)[0]), "They stand before it: " + a.position() + " at " + s);
            var apex = in[0].apex();
            helper.assertTrue(apex != null && Math.hypot(apex.getX() - s.x(), apex.getZ() - s.z()) < 1.5, "and it is where it was seen to bow");
            helper.assertTrue(ApexPowers.earned(a).equals(List.of(ApexMove.ANCHOR)), "Its anchor is theirs");
            Arenas.leave(a);
        }).thenSucceed();
    }

    /** Cacti all over the Badlands' arena: the scene is held there, and none of them stands before the view or in a body. */
    @GameTest(template = "floor", batch = "grantView", timeoutTicks = PATIENCE)
    public static void aGrantIsSeenWhole(GameTestHelper helper) {
        ServerPlayer a = visitor(helper, 4.5);
        var land = ApexDesigns.Lair.BADLANDS;
        helper.assertTrue(Grants.forTestsBegin(List.of(a), land, ApexDesigns.load(helper.getLevel(), land.design), List.of(), false) == Arenas.Answer.COMING, "They may go");
        Arena[] in = new Arena[1];
        helper.startSequence().thenWaitUntil(() -> there(helper, List.of(a))).thenExecuteAfter(ArenaRules.READY + 5, () -> {
            in[0] = Arenas.forTestsArena(a);
            var level = in[0].level();
            var mid = in[0].apex().blockPosition();
            for (int x = -44; x <= 44; x += 4) for (int z = -44; z <= 44; z += 4) {
                var at = new net.minecraft.core.BlockPos.MutableBlockPos(mid.getX() + x, mid.getY() + 6, mid.getZ() + z);
                while (at.getY() > mid.getY() - 6 && level.getBlockState(at.below()).isAir()) at.move(0, -1, 0);
                for (int y = 0; y < 3; y++) if (level.getBlockState(at.above(y)).isAir()) level.setBlock(at.above(y), net.minecraft.world.level.block.Blocks.CACTUS.defaultBlockState(), 18);
            }
            Grants.forTestsWin(List.of(a));
        }).thenExecuteAfter(DeathMotion.ticks("ravager", true) + 8, () -> {
            var s = Grants.forTestsStage(in[0]);
            helper.assertTrue(s != null && onMark(a, s, GrantBeats.marks(1)[0]), "They stand before it: " + a.position() + " at " + s);
            helper.assertTrue(Grants.forTestsHidden(in[0], 1) == 0, "and nothing hides them or it: " + Grants.forTestsHidden(in[0], 1));
            Arenas.leave(a);
        }).thenSucceed();
    }

    /** The Nether's apex has no arena: two who befriend it are stood before it where it lives, and nothing hurts them until it is over. */
    @GameTest(template = "floor", batch = "grantNether", timeoutTicks = 600)
    public static void aGrantWithoutAnArena(GameTestHelper helper) {
        ServerPlayer a = visitor(helper, 2.5), b = visitor(helper, 6.5), c = visitor(helper, 4.5);
        var apex = Primordia.CREATURE.get().create(helper.getLevel());
        apex.setGenome(ApexDesigns.load(helper.getLevel(), ApexDesigns.SOUL_SAND));
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        apex.setNoAi(true);
        apex.moveTo(helper.absoluteVec(new Vec3(4.5, 2, 1.5)));
        helper.getLevel().addFreshEntity(apex);
        Grants.forTestsNetherWin(a, apex, true);
        Grants.forTestsNetherWin(b, apex, true);
        helper.assertTrue(ApexPowers.earned(a).equals(List.of(ApexMove.GRASP)) && ApexPowers.earned(c).isEmpty(), "Its hand is theirs, and not whoever stood by");
        helper.startSequence().thenExecuteAfter(40, () -> {
            var s = Grants.forTestsStage(apex);
            helper.assertTrue(s != null, "The scene begins");
            double[][] marks = GrantBeats.marks(2);
            helper.assertTrue(onMark(a, s, marks[0]) && onMark(b, s, marks[1]), "with both on their marks: " + a.position() + ", " + b.position() + " at " + s);
            helper.assertTrue(!hurts(a) && !hurts(b) && hurts(c), "Nothing hurts them in it");
        }).thenExecuteAfter(SCENE + 12, () -> {
            helper.assertTrue(Grants.forTestsStage(apex) == null && hurts(a), "and it is over");
            apex.discard();
        }).thenSucceed();
    }
}
