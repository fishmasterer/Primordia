package dev.primordia.neoforge.test;

import dev.primordia.core.companion.Bond;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.BondFights;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;

/** Going down as a team: who can still be helped, giving up, and getting up by a Nest. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class DownedGameTests {
    private DownedGameTests() {}

    /** A fresh player can't be hurt for its first 3 s. */
    private static final int READY = 70;

    private static ServerPlayer player(GameTestHelper helper, double x) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(x, 1, 4)));
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        return p;
    }

    private static ServerPlayer[] team(GameTestHelper helper) {
        // A Nest another test left close by would get them up.
        BlockPos here = helper.absolutePos(new BlockPos(3, 1, 4));
        int reach = CompanionRules.DOWNED_NEST_RANGE + 4;
        for (BlockPos at : BlockPos.betweenClosed(here.offset(-reach, -4, -reach), here.offset(reach, 8, reach)))
            if (helper.getLevel().getBlockEntity(at) instanceof NestBlockEntity) helper.getLevel().removeBlock(at, false);
        ServerPlayer a = player(helper, 2), b = player(helper, 5);
        Teams.offer(a, b);
        Teams.offer(b, a);
        helper.assertTrue(Teams.allied(a, b), "Teamed");
        return new ServerPlayer[]{a, b};
    }

    private static void beat(ServerPlayer p) {
        p.hurt(p.damageSources().generic(), 1000);
    }

    /** Mock players have no connection, so nothing sends their own tick event. */
    private static void ticking(GameTestHelper helper, ServerPlayer... players) {
        helper.onEachTick(() -> {
            for (ServerPlayer p : players) if (p.isAlive()) NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(p));
        });
    }

    private static void nest(GameTestHelper helper, ServerPlayer owner) {
        BlockPos at = new BlockPos(2, 1, 2);
        helper.setBlock(at, Primordia.NEST.get());
        ((NestBlockEntity) helper.getBlockEntity(at)).claim(owner);
    }

    @GameTest(template = "floor", batch = "downedTeam", timeoutTicks = 200)
    public static void aTeamThatIsAllDownDies(GameTestHelper helper) {
        ServerPlayer[] t = team(helper);
        helper.runAtTickTime(READY, () -> {
            beat(t[0]);
            helper.assertTrue(t[0].isAlive() && Forms.isDowned(t[0]), "The first goes down: a teammate stands by");
            beat(t[1]);
            helper.assertTrue(t[1].isDeadOrDying() && !Forms.isDowned(t[1]), "The last one standing dies");
            helper.assertTrue(t[0].isDeadOrDying() && !Forms.isDowned(t[0]), "And so does the one nobody can help now");
            Teams.leave(t[0]);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "downedGiveUp", timeoutTicks = 200)
    public static void givingUpEndsOnlyYourOwnWait(GameTestHelper helper) {
        ServerPlayer[] t = team(helper);
        helper.runAtTickTime(READY, () -> {
            Forms.giveUp(t[0]);
            helper.assertTrue(t[0].isAlive(), "Nothing to give up while standing");
            beat(t[0]);
            Forms.knockDownForTest(t[1]);
            Forms.giveUp(t[0]);
            helper.assertTrue(t[0].isDeadOrDying() && !Forms.isDowned(t[0]), "Gave up");
            helper.assertTrue(t[1].isAlive() && Forms.isDowned(t[1]), "A teammate's wait is their own");
            Teams.leave(t[0]);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "downedNest", timeoutTicks = 400)
    public static void aNestGetsTheDownedBackUp(GameTestHelper helper) {
        ServerPlayer[] t = team(helper);
        nest(helper, t[0]);
        ticking(helper, t);
        helper.runAtTickTime(READY, () -> {
            beat(t[0]);
            beat(t[1]);
            helper.assertTrue(Forms.isDowned(t[0]) && Forms.isDowned(t[1]), "By a Nest both go down: it gets them up");
        });
        helper.runAtTickTime(READY + CompanionRules.DOWNED_NEST_TICKS - 5, () ->
                helper.assertTrue(Forms.isDowned(t[0]) && Forms.isDowned(t[1]), "Not at once"));
        helper.runAtTickTime(READY + CompanionRules.DOWNED_NEST_TICKS + 15, () -> {
            for (ServerPlayer p : t) helper.assertTrue(p.isAlive() && !Forms.isDowned(p)
                    && p.getHealth() >= p.getMaxHealth() * CompanionRules.REVIVE_HEALTH - 0.01, "Back up at half health: " + p.getHealth());
            Teams.leave(t[0]);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "downedGuardian", timeoutTicks = 200)
    public static void aPackmateStandingOverOneIsHopeForBothUntilItIsGone(GameTestHelper helper) {
        ServerPlayer[] t = team(helper);
        ticking(helper, t);
        BondFights.resetStandOver(t[1]);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 3));
        c.setGenome(Presets.ALL.get("hexapod").apply(UUID.randomUUID()));
        c.tame(t[1]);
        c.bond.add(Bond.Tier.LOYAL.from);
        helper.runAtTickTime(READY, () -> {
            beat(t[0]);
            beat(t[1]);
            helper.assertTrue(Forms.isDowned(t[0]) && Forms.isDowned(t[1]), "It may still get its owner up, who can help the other");
        });
        helper.runAtTickTime(READY + 30, () -> {
            helper.assertTrue(Forms.isDowned(t[0]) && Forms.isDowned(t[1]), "While it stands, both wait");
            c.discard();
        });
        helper.runAtTickTime(READY + 50, () -> {
            helper.assertTrue(t[0].isDeadOrDying() && t[1].isDeadOrDying(), "Once it is gone, both die");
            Teams.leave(t[0]);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "downedStranger", timeoutTicks = 200)
    public static void aStrangersNestIsNoHelp(GameTestHelper helper) {
        ServerPlayer[] t = team(helper);
        nest(helper, player(helper, 7));
        helper.runAtTickTime(READY, () -> {
            beat(t[0]);
            beat(t[1]);
            helper.assertTrue(t[0].isDeadOrDying() && t[1].isDeadOrDying(), "Someone else's Nest saves nobody");
            Teams.leave(t[0]);
            helper.succeed();
        });
    }
}
