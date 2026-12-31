package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.CivHints;
import dev.primordia.neoforge.civ.CivLessons;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.vehicle.BoltThrowers;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.KnockOuts;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.WreckEntity;
import dev.primordia.neoforge.civ.war.Machines;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.Storm;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.Prompts;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** War vehicles among people in a siege: boarded alone and left alone with an escort, guards in cover, and out of the way of one that moves. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MachineGameTests {
    private MachineGameTests() {}

    /** The assault is on, its garrison stands, and the town's player is out of harm's way before the north gate. */
    private static void open(SiegeGameTests.Field f, int out) {
        f.p().setInvulnerable(true);
        f.p().moveTo(f.before(out).getX() + 0.5, f.before(out).getY(), f.before(out).getZ() + 0.5);
        f.night();
        f.night();
    }

    /** One of the town's own on foot at a place, which nothing hurts and which stays there. */
    private static CreatureEntity companion(SiegeGameTests.Field f, BlockPos at) {
        CreatureEntity c = SiegeGameTests.creature(f, at);
        c.tame(f.p());
        c.setInvulnerable(true);
        c.setNoAi(true);
        return c;
    }

    @GameTest(template = "floor", batch = "siege_boarded", timeoutTicks = 900)
    public static void aLoneRamIsBoardedAndKnockedOut(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 55000);
        helper.runAfterDelay(5, () -> {
            VehicleEntity ram = f.vehicle(f.before(3), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
            open(f, 24);
            float hull = ram.getHealth();
            int[] most = new int[1];
            helper.succeedWhen(() -> {
                most[0] = Math.max(most[0], Machines.forTestsBoarders(ram)[0]);
                helper.assertTrue(ram.knockedOut(), "Not yet knocked out: " + most[0] + " were on it");
                helper.assertTrue(most[0] >= 1 && most[0] <= 3 && ram.getHealth() < hull, "One to three of them climb on: " + most[0]);
                helper.assertTrue(Machines.forTestsBoarders(ram)[1] == 0, "And they let it be then");
                helper.assertTrue(Journals.get(f.p()).hasLearned(CivHints.BOARDED), "The first time, its players are told why");
                f.done();
            });
        });
    }

    @GameTest(template = "floor", batch = "siege_escorted", timeoutTicks = 700)
    public static void anEscortedRamIsLeftAlone(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 55400);
        helper.runAfterDelay(5, () -> {
            VehicleEntity ram = f.vehicle(f.before(3), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
            java.util.List<CreatureEntity> own = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                CreatureEntity c = companion(f, f.before(5).offset(i - 2, 0, 0));
                own.add(c);
            }
            open(f, 24);
            int[] ticks = new int[1];
            helper.succeedWhen(() -> {
                if (++ticks[0] <= 300 && Machines.forTestsBoarders(ram)[1] > 0) ticks[0] = 100_000; // never comes true
                if (ticks[0] == 300) own.forEach(CreatureEntity::discard);
                helper.assertTrue(ticks[0] < 100_000, "Nobody goes for one with four beside it");
                helper.assertTrue(ticks[0] > 300 && !ram.knockedOut() && Machines.forTestsBoarders(ram)[0] > 0, "Without them it is boarded, after " + ticks[0]);
                f.done();
            });
        });
    }

    @GameTest(template = "floor", batch = "siege_pinned", timeoutTicks = 400)
    public static void aGuardUnderABoltThrowerIsPinnedAndUnhurt(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 55800);
        helper.runAfterDelay(5, () -> {
            open(f, 14);
            CreatureEntity guard = Sieges.forTestsDefenders(f.level(), f.city()).stream().filter(g -> g.distanceTo(f.p()) < 40).findFirst().orElseThrow();
            Vec3 at = Vec3.atBottomCenterOf(f.before(10));
            guard.moveTo(at.x, at.y, at.z);
            VehicleEntity cart = f.vehicle(f.before(16), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.BOLT_THROWER);
            f.p().startRiding(cart, true);
            f.p().lookAt(EntityAnchorArgument.Anchor.EYES, guard.getBoundingBox().getCenter());
            float whole = guard.getHealth();
            helper.assertTrue(BoltThrowers.forTestsShoot(f.level(), cart), "It is in sight");
            helper.assertTrue(Machines.forTestsPinned(guard), "It takes cover");
            BoltThrowers.forTestsLand();
            helper.assertTrue(guard.getHealth() == whole, "Nothing reaches it there: " + guard.getHealth() + " of " + whole);
            helper.assertTrue(!BoltThrowers.forTestsShoot(f.level(), cart) || Machines.forTestsPinned(guard), "And nobody aims at it again");
            // By hand it is as easy to hit as ever.
            f.p().stopRiding();
            guard.invulnerableTime = 0;
            guard.hurt(f.level().damageSources().playerAttack(f.p()), 1);
            helper.assertTrue(guard.getHealth() < whole, "People reach it");
            helper.runAfterDelay(170, () -> {
                helper.assertTrue(!Machines.forTestsPinned(guard), "After 8 seconds it is up again");
                cart.discard();
                f.done();
                helper.succeed();
            });
        });
    }

    /** The siege goes on, a second of it each second. */
    private static void seconds(GameTestHelper helper, SiegeGameTests.Field f) {
        helper.onEachTick(() -> {
            if (helper.getTick() > 10 && helper.getTick() % 20 == 0 && Sieges.on(f.server(), f.city()).filter(Sieges.Siege::fighting).isPresent()) f.night();
        });
    }

    private static int force(SiegeGameTests.Field f) {
        return RivalCityData.get(f.server()).race(f.city()).at(Bar.FORCE, f.town().id()) / 100;
    }

    /** The first line of the tracker for its player. */
    private static String first(SiegeGameTests.Field f) {
        var lines = CivLessons.goals(f.p(), f.town(), java.util.List.of());
        return lines.isEmpty() ? "" : lines.get(0).text();
    }

    /** What vehicles do in a siege is told once the town holds a city, has a Workshop and besieges a city with a wall. */
    @GameTest(template = "floor", batch = "siege_lesson", timeoutTicks = 200)
    public static void vehiclesAreIntroducedAtASecondCitysCamp(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 63400);
        helper.runAfterDelay(5, () -> {
            f.p().setInvulnerable(true);
            TownSavedData.get(f.server()).put(f.town().withLevel(2));
            var data = RivalCityData.get(f.server());
            data.put(data.standing(f.city(), f.town().id(), 0).metNow());
            while (CivHints.introduce(f.p())) if (Prompts.met(f.p(), "siege_vehicles")) break;
            helper.assertTrue(!Prompts.met(f.p(), "siege_vehicles"), "Not at a first city");
            var other = data.atlas(f.town().id()).stream().filter(c -> !c.equals(f.city())).findFirst().orElseThrow();
            RivalCities.join(f.server(), other, f.town().id(), HeldKind.OCCUPIED, 50);
            helper.assertTrue(!CivHints.introduce(f.p()) || !Prompts.met(f.p(), "siege_vehicles"), "Nor without a Workshop");
            TownSavedData.get(f.server()).addBuilding(f.town().id(), new TownBuilding.Placed(TownBuilding.WORKSHOP, CityPlan.plots(2).get(0), java.util.UUID.randomUUID(), true));
            helper.assertTrue(CivHints.introduce(f.p()) && Prompts.met(f.p(), "siege_vehicles"), "With both it comes, whatever else waits");
            f.done();
            helper.succeed();
        });
    }

    /** A ram that got to the Hall early does nothing there, and once the walls are won it breaks the doors, which is the last of the town's Force. */
    @GameTest(template = "floor", batch = "siege_doors", timeoutTicks = 300)
    public static void theHallsDoorsFallOnlyOnceTheWallsAreWon(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 56200);
        helper.runAfterDelay(5, () -> {
            open(f, 24);
            Vec3 step = Storm.forTestsDoorstep(f.level(), f.city(), false);
            VehicleEntity ram = f.vehicle(BlockPos.containing(step), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
            ram.setInvulnerable(true);
            helper.assertTrue(Sieges.inParty(f.level(), ram), "It belongs to the siege");
            f.p().startRiding(ram, true);
            for (int i = 0; i < 4; i++) f.night();
            helper.assertTrue(Storm.forTestsDoors(f.city()).isEmpty() && f.siege().fighting(), "Its defenders still hold");
            helper.assertTrue(!first(f).startsWith("Break the doors of "), "So nothing sends them to the doors: " + first(f));
            f.down();
            f.night();
            int left = Storm.forTestsDoors(f.city()).orElse(-1);
            helper.assertTrue(left == 400 && force(f) == 60, "The walls are won and the doors whole: " + left + ", Force " + force(f));
            for (int i = 0; i < 20; i++) f.night();
            helper.assertTrue(first(f).startsWith("Break the doors of "), "The tracker's first line is the doors now: " + first(f));
            left = Storm.forTestsDoors(f.city()).orElse(-1);
            helper.assertTrue(left == 200 && force(f) >= 75 && force(f) <= 80, "Ten blows of a ram are half of them: " + left + ", Force " + force(f));
            f.timeUp();
            helper.assertTrue(force(f) == 0, "Called off, it falls back: " + force(f));
            ram.discard();
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_carrier", timeoutTicks = 1600)
    public static void aPlatedWagonSetsASquadDownAtTheWall(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 56600);
        seconds(helper, f);
        helper.runAfterDelay(5, () -> {
            VehicleEntity wagon = f.vehicle(f.before(34), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.IRON_PLATING);
            wagon.setInvulnerable(true);
            helper.assertTrue(Sieges.inParty(f.level(), wagon), "It belongs to the siege");
            f.p().setInvulnerable(true);
            f.p().moveTo(f.before(24).getX() + 8.5, f.before(24).getY(), f.before(24).getZ() + 0.5);
            SiegeGameTests.party(f, 24);
            f.night();
            Machines.forTestsGo(f.city(), f.p());
            int[] most = new int[1];
            double[] near = {100};
            helper.succeedWhen(() -> {
                int aboard = wagon.getPassengers().size();
                most[0] = Math.max(most[0], aboard);
                near[0] = Math.min(near[0], Math.abs(wagon.getZ() - f.before(0).getZ()));
                helper.assertTrue(most[0] >= 3 && aboard == 0 && near[0] < 12, "A squad gets in, rides up and gets out: " + most[0] + " were aboard, " + aboard + " are, " + near[0] + " off, at " + wagon.position() + ", troops " + Sieges.forTestsStormers(f.city()).size() + ", seats " + wagon.stats().seats());
                wagon.discard();
                f.done();
            });
        });
    }

    /** The gate is down and nobody defends the city any more: the ram's crew drives it in and beats the Hall's doors down. It takes 1,600 to 2,200 ticks, and now and then more. */
    @GameTest(template = "floor", batch = "siege_rolls_in", timeoutTicks = 3600)
    public static void aRamRollsInOnceTheGateIsHeld(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 57000);
        seconds(helper, f);
        helper.runAfterDelay(5, () -> {
            VehicleEntity ram = f.vehicle(f.before(24), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
            ram.setInvulnerable(true);
            helper.assertTrue(Sieges.inParty(f.level(), ram), "It belongs to the siege");
            f.p().setInvulnerable(true);
            f.p().moveTo(f.before(24).getX() + 8.5, f.before(24).getY(), f.before(24).getZ() + 0.5);
            SiegeGameTests.party(f, 24);
            f.night();
            f.night();
            Vec3 step = Storm.forTestsDoorstep(f.level(), f.city(), false);
            Sieges.forTestsOpenGate(f.level(), f.city(), SiegeRules.Gate.NORTH);
            f.down();
            boolean[] came = new boolean[1];
            helper.succeedWhen(() -> {
                came[0] |= Math.hypot(ram.getX() - step.x, ram.getZ() - step.z) <= ram.getBbWidth() / 2 + 4 && ram.getY() < step.y + 1; // at the doors, and on no roof
                boolean fell = RivalCities.holder(f.server(), f.city()).equals(java.util.Optional.of(f.town().id()));
                helper.assertTrue(came[0] && fell, "It drives in: " + came[0] + " at " + ram.position() + " to " + step + ", doors " + Storm.forTestsDoors(f.city()) + ", taken " + fell + ", defenders " + Sieges.forTestsDefenders(f.level(), f.city()).size() + " and " + Storm.forTestsReserve(f.city()) + ", troops " + Sieges.forTestsStormers(f.city()).size() + ", crew " + ram.getPassengers().size());
                ram.discard();
                f.done();
            });
        });
    }

    /** A hero on foot leads the way in that those beside them take, and none from a seat or when they are down. */
    @GameTest(template = "floor", batch = "siege_hero_leads", timeoutTicks = 200)
    public static void aHeroOnFootLeadsOneWayIn(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 57800);
        helper.runAfterDelay(5, () -> {
            f.p().setInvulnerable(true);
            f.p().moveTo(f.before(24).getX() + 0.5, f.before(24).getY(), f.before(24).getZ() + 0.5);
            SiegeGameTests.party(f, 24);
            f.night();
            Sieges.forTestsOpenGate(f.level(), f.city(), SiegeRules.Gate.NORTH);
            for (int i = 0; i < 4; i++) f.night();
            var out = Sieges.forTestsStormers(f.city());
            helper.assertTrue(!out.isEmpty() && Sieges.forTestsLed(f.level(), f.city()).isEmpty(), "Troops are out and nobody leads them: " + out.size());
            CreatureEntity hero = HeroGameTests.companion(helper, f.p());
            hero.moveTo(out.getFirst().position());
            helper.assertTrue(Sieges.forTestsLed(f.level(), f.city()).isEmpty(), "A companion who is no hero leads nobody");
            helper.assertTrue(dev.primordia.neoforge.civ.hero.Heroes.name(f.p(), hero), "A hero");
            helper.assertTrue(Sieges.forTestsLed(f.level(), f.city()).size() == 1, "They lead one way: " + Sieges.forTestsLed(f.level(), f.city()));
            VehicleEntity cart = f.vehicle(f.before(20), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.RAM);
            hero.startRiding(cart, true);
            helper.assertTrue(Sieges.forTestsLed(f.level(), f.city()).isEmpty(), "Whoever drives leads nobody on foot");
            cart.discard();
            hero.discard();
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_banner_falls", timeoutTicks = 200)
    public static void aFallenBannerLeavesWhatIsKnockedOut(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 57400);
        helper.runAfterDelay(5, () -> {
            open(f, 24);
            VehicleEntity ram = f.vehicle(f.before(6), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.RAM), whole = f.vehicle(f.before(9), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.RAM);
            helper.assertTrue(Sieges.inParty(f.level(), ram) && Sieges.inParty(f.level(), whole), "Both belong to the siege");
            KnockOuts.forTestsKnockOut(ram);
            Sieges.bannerDown(f.server(), f.level(), f.banner());
            helper.assertTrue(ram.isRemoved() && !whole.isRemoved(), "What lay knocked out is lost and the other is not");
            helper.assertTrue(!f.level().getEntitiesOfClass(WreckEntity.class, new net.minecraft.world.phys.AABB(f.before(6)).inflate(6)).isEmpty() || !f.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(f.before(6)).inflate(6)).isEmpty(), "Its parts lie there");
            whole.discard();
            f.done();
            helper.succeed();
        });
    }
}
