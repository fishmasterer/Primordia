package dev.primordia.neoforge.test;

import dev.primordia.core.contest.Contest;
import dev.primordia.core.contest.ContestRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.contest.Championships;
import dev.primordia.neoforge.contest.ContestsData;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.ContestPayload;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Championships (docs/championships.md): the prize stays as it was announced, nobody dies, and one try is one try. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ChampionshipGameTests {
    private ChampionshipGameTests() {}

    /** A chief at their Totem, with a championship open. */
    private static ServerPlayer chief(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 3.5)));
        var d = Evolution.get(p);
        var done = new HashSet<>(d.stages().completed());
        done.add(Stage.TIDE_POOL);
        done.add(Stage.CREATURE);
        Evolution.set(p, d.withStages(d.stages().withCompleted(done)));
        p.getInventory().clearContent();
        p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.TRIBE));
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(UUID.randomUUID())));
        Tribe t = RivalGameTests.tribe(helper, 1);
        var data = TribeSavedData.get(p.server);
        data.remove(t.id());
        t = new Tribe(t.id(), p.getUUID(), t.name(), t.totem(), t.copy(), t.food(), t.members(), 2, 0, 0, t.freeHatched(), t.nextFreeHatch(), 0, t.foundedDay(), 1);
        data.put(t);
        Rivals.appear(p.server, t);
        helper.assertTrue(Championships.announceNow(p), "One is open");
        p.setHealth(p.getMaxHealth());
        return p;
    }


    private static boolean strike(ServerPlayer p, CreatureEntity c, float amount) {
        c.invulnerableTime = 0;
        return c.hurt(ColosseumGameTests.sure(p), amount);
    }

    @GameTest(template = "floor", batch = "contest_win", timeoutTicks = 200)
    public static void threeBoutsWinThePrizeThatWasOnShow(GameTestHelper helper) {
        ServerPlayer p = chief(helper);
        Contest c = Championships.open(p).orElseThrow();
        helper.assertTrue(Championships.announceNow(p) && Championships.open(p).orElseThrow() == c, "Asking again changes nothing");
        helper.assertTrue(Championships.enter(p) && !Championships.enter(p), "Entered, once");
        int[] beaten = {0};
        helper.onEachTick(() -> {
            if (Championships.round(p) != beaten[0]) return;
            Championships.forTestsHurry(p);
            CreatureEntity foe = Championships.rival(p);
            if (foe == null || !foe.isAlive()) return;
            var strength = ContestRules.strength(c.opponent(beaten[0]).grade());
            helper.assertTrue(foe.getMaxHealth() >= strength.health() * .75 - .01 && foe.getMaxHealth() <= strength.health() * 1.1 + .01 && foe.getName().getString().equals(c.opponent(beaten[0]).name()), "As strong as their grade, shaped by their body: " + foe.getMaxHealth());
            strike(p, foe, 10_000);
            helper.assertTrue(foe.isAlive() && foe.getHealth() == foe.getMaxHealth(), "They yield and come to no harm");
            beaten[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(beaten[0] == 3 && Championships.round(p) < 0, "All three beaten: " + beaten[0]);
            var won = Weapons.book(p.server, p.getUUID()).weapons();
            helper.assertTrue(won.size() == 1 && won.getFirst().won() && won.getFirst().design().equals(c.prize()) && won.getFirst().quality() == c.quality(), "The very prize: " + won);
            helper.assertTrue(Championships.open(p).isEmpty() && !Championships.enter(p), "And it is over");
        });
    }

    @GameTest(template = "floor", batch = "contest_lose", timeoutTicks = 100)
    public static void aBeatenChiefYieldsAndLivesAndHasNoSecondTry(GameTestHelper helper) {
        ServerPlayer p = chief(helper), other = TestPlayers.survival(helper);
        TestPlayers.ready(other);
        other.moveTo(p.position());
        CreatureEntity friend = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 5));
        friend.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        friend.setNoAi(true);
        Championships.enter(p);
        boolean[] struck = {false};
        helper.onEachTick(() -> {
            Championships.forTestsHurry(p);
            CreatureEntity foe = Championships.rival(p);
            if (struck[0] || foe == null) return;
            struck[0] = true;
            float full = foe.getHealth();
            strike(other, foe, 5);
            foe.hurt(foe.damageSources().mobAttack(friend), 5);
            foe.hurt(foe.damageSources().onFire(), 5);
            helper.assertTrue(foe.getHealth() == full, "Nobody but the chief can hurt a fighter");
            friend.setTarget(foe);
            helper.assertTrue(friend.getTarget() == null, "Or turn on them");
            other.invulnerableTime = 0;
            float whole = other.getHealth();
            other.hurt(foe.damageSources().mobAttack(foe), 5);
            helper.assertTrue(other.getHealth() == whole, "Nor do they hurt anyone else");
            p.invulnerableTime = 0;
            float mine = p.getHealth();
            p.hurt(p.damageSources().playerAttack(other), 5);
            helper.assertTrue(p.getHealth() == mine, "No other player hurts the chief");
            helper.assertTrue(foe.weapon().isEmpty(), "What a fighter carries is only for show");
            int standing = dev.primordia.neoforge.faction.Relations.standing(p, dev.primordia.neoforge.social.Social.species(foe));
            strike(p, foe, 5);
            helper.assertTrue(dev.primordia.neoforge.faction.Relations.standing(p, dev.primordia.neoforge.social.Social.species(foe)) == standing, "A bout costs no friends");
            helper.assertTrue(foe.getHealth() < full && Championships.round(p) == 0, "The chief can");
            p.invulnerableTime = 0;
            p.hurt(foe.damageSources().mobAttack(foe), 1000);
            helper.assertTrue(p.isAlive() && !Forms.isDowned(p) && p.getHealth() > p.getMaxHealth() * ContestRules.YIELD, "A blow that would kill makes them yield: " + p.getHealth());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(struck[0] && Championships.round(p) < 0, "It is over");
            helper.assertTrue(Championships.rival(p) == null && Championships.open(p).isEmpty() && !Championships.enter(p), "With no second try");
            helper.assertTrue(Weapons.book(p.server, p.getUUID()).weapons().isEmpty() && p.isAlive(), "And no prize");
        });
    }

    @GameTest(template = "floor", batch = "contest_leave", timeoutTicks = 100)
    public static void whoeverLeavesTheRingHasLost(GameTestHelper helper) {
        ServerPlayer p = chief(helper);
        Vec3 here = p.position();
        p.moveTo(here.add(0, 60, 0));
        helper.assertFalse(Championships.enter(p), "Not from far away");
        p.moveTo(here);
        helper.assertTrue(Championships.enter(p), "By the Totem");
        p.moveTo(here.add(0, 60, 0));
        helper.succeedWhen(() -> helper.assertTrue(Championships.round(p) < 0 && Championships.open(p).isEmpty(), "Lost"));
    }

    @GameTest(template = "floor", batch = "contest_far", timeoutTicks = 500)
    public static void aRivalFollowsOntoAPillar(GameTestHelper helper) {
        ServerPlayer p = chief(helper);
        helper.assertTrue(Championships.enter(p), "In");
        BlockPos top = helper.absolutePos(new BlockPos(3, 6, 3));
        helper.getLevel().setBlockAndUpdate(top.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        p.moveTo(top.getX() + .5, top.getY(), top.getZ() + .5);
        helper.onEachTick(() -> {
            Championships.forTestsHurry(p);
            p.setHealth(p.getMaxHealth());
        });
        helper.succeedWhen(() -> {
            var rival = Championships.rival(p);
            java.util.function.BooleanSupplier up = () -> rival != null && rival.getY() > top.getY() - .5;
            helper.assertTrue(up.getAsBoolean(), "It is put up there too: " + (rival == null ? "none" : rival.position().subtract(p.position())));
            // Now and then those who live in a settlement are fetched off a roof: when that fell on this very tick nobody was up there.
            dev.primordia.neoforge.entity.OffRoofs.forTestsLook(rival);
            if (!up.getAsBoolean()) helper.fail("It stays up there: " + rival.position().subtract(p.position()));
        });
    }

    @GameTest(template = "floor", batch = "contest_full")
    public static void noRoomForThePrizeNoContest(GameTestHelper helper) {
        ServerPlayer p = chief(helper);
        Weapons.forTest(p.server, p.getUUID(), b -> {
            while (b.weapons().size() < dev.primordia.core.weapon.WeaponBook.MOST_WEAPONS)
                b = b.with(new dev.primordia.core.weapon.Weapon(UUID.randomUUID(), dev.primordia.core.weapon.Design.FIRST, dev.primordia.core.weapon.Quality.PLAIN, "", true, Optional.empty()));
            return b;
        });
        helper.assertTrue(!Championships.enter(p) && Championships.open(p).isPresent(), "Not entered, and it waits");
        helper.succeed();
    }

    /** A championship is saved and sent whole, and one that can't be read takes no other with it. */
    @GameTest(template = "floor", batch = "contest_save")
    public static void aChampionshipIsSavedAndSentWhole(GameTestHelper helper) {
        ServerPlayer p = chief(helper);
        Contest c = Championships.open(p).orElseThrow();
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        var tag = ContestsData.CONTEST.encodeStart(ops, c).getOrThrow();
        helper.assertTrue(ContestsData.CONTEST.parse(ops, tag).getOrThrow().equals(c), "Read back as it was");
        var all = dev.primordia.core.contest.Contests.EMPTY.announced(new UUID(1, 1), c).announced(new UUID(1, 2), c).ended(new UUID(1, 3), 9);
        var saved = (net.minecraft.nbt.CompoundTag) ContestsData.CODEC.encodeStart(ops, all).getOrThrow();
        saved.getCompound("Chiefs").getCompound(new UUID(1, 1).toString()).getCompound("Open").getList("Rivals", 10).remove(0);
        var read = ContestsData.CODEC.parse(ops, saved).getOrThrow();
        helper.assertTrue(read.open(new UUID(1, 1)).isEmpty() && read.open(new UUID(1, 2)).orElseThrow().equals(c) && read.entries().get(new UUID(1, 3)).next() == 9,
                "A draw with a gap is left out alone");

        Genome g = Presets.ALL.get("starter").apply(new UUID(3, 3));
        var msg = new ContestPayload(Optional.of(c), 1, Map.of(g.id(), g));
        var buf = io.netty.buffer.Unpooled.buffer();
        ContestPayload.STREAM_CODEC.encode(buf, msg);
        helper.assertTrue(ContestPayload.STREAM_CODEC.decode(buf).equals(msg) && buf.readableBytes() == 0, "Sent whole");
        helper.succeed();
    }
}
